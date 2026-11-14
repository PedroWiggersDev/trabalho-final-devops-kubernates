# Scriptum em Kubernetes (staging)

Os manifests em [`k8s/`](./k8s) executam o gateway Kong, os microsserviços Auth, Note Manager e OCR, além de PostgreSQL, RabbitMQ, Prometheus e Grafana em um Minikube local. A aplicação fica no namespace `scriptum-staging`; a observabilidade, no namespace `scriptum-monitoring`.

## Pré-requisitos

- Docker, Minikube, `kubectl`, `openssl` e Python 3
- Docker Desktop iniciado e contexto `desktop-linux` disponível
- 6 CPUs e pelo menos 8 GiB de memória disponíveis para o Minikube

## Subir o ambiente

1. Inicie o cluster e habilite os componentes necessários:

   ```bash
   minikube start --cpus=6 --memory=8192 --disk-size=30g
   minikube addons enable ingress
   minikube addons enable metrics-server
   minikube addons enable dashboard
   ```

2. Confira os arquivos de Secrets locais. Eles são ignorados pelo Git. Neste workspace já estão preenchidos; em uma cópia nova, crie-os a partir dos exemplos e substitua todos os campos `REPLACE_...`:

   ```bash
   test -f k8s/app/secrets.yaml || cp k8s/app/secrets.yaml.example k8s/app/secrets.yaml
   test -f k8s/observability/grafana/secret.yaml || cp k8s/observability/grafana/secret.yaml.example k8s/observability/grafana/secret.yaml
   ```

   Use valores aleatórios, incluindo uma chave JWT de pelo menos 32 caracteres (por exemplo, `openssl rand -hex 32`). Não versione Secrets reais.

3. Use o Docker Desktop para construir as três imagens. **Não execute `eval "$(minikube docker-env)"`**: este cluster usa containerd e a variável `DOCKER_HOST` resultante causa erro no Buildx. Limpe essa variável e selecione o builder do Docker Desktop:

   ```bash
   unset DOCKER_HOST DOCKER_TLS_VERIFY DOCKER_CERT_PATH
   docker context use desktop-linux
   docker buildx use desktop-linux
   docker buildx inspect --bootstrap

   docker buildx build --builder desktop-linux --load -t scriptum-auth:staging ./scriptum-auth-main
   docker buildx build --builder desktop-linux --load -t scriptum-note-manager:staging ./scriptum-note-manager-main
   docker buildx build --builder desktop-linux --load -t scriptum-ocr:staging ./scriptumOcr-main
   ```

   `docker buildx inspect --bootstrap` deve indicar o builder `desktop-linux` como disponível. Depois, carregue as imagens para que o containerd do Minikube consiga usá-las:

   ```bash
   minikube image load scriptum-auth:staging
   minikube image load scriptum-note-manager:staging
   minikube image load scriptum-ocr:staging
   ```

4. Aplique os manifests e aguarde os workloads ficarem prontos:

   ```bash
   kubectl apply -k k8s
   kubectl get pods -n scriptum-staging
   kubectl get pods -n scriptum-monitoring
   kubectl rollout status deployment/postgres -n scriptum-staging
   kubectl rollout status statefulset/rabbitmq -n scriptum-staging
   kubectl rollout status deployment/auth -n scriptum-staging
   kubectl rollout status deployment/note-manager -n scriptum-staging
   kubectl rollout status deployment/ocr -n scriptum-staging
   kubectl rollout status deployment/kong -n scriptum-staging
   kubectl rollout status deployment/prometheus -n scriptum-monitoring
   kubectl rollout status deployment/grafana -n scriptum-monitoring
   ```

   Os três microsserviços e o gateway têm no mínimo duas réplicas; os HPAs dos microsserviços podem escalar até cinco. PostgreSQL, RabbitMQ, Prometheus e Grafana usam uma réplica no cluster local.

## Acessar a aplicação

Associe `scriptum.local` ao IP informado por `minikube ip` no arquivo hosts da máquina, ou envie o cabeçalho `Host` diretamente:

```bash
curl -H 'Host: scriptum.local' \
  -H 'Content-Type: application/json' \
  --data '{"usuario":"YOUR_AUTH_ADMIN_USERNAME","senha":"YOUR_AUTH_ADMIN_PASSWORD"}' \
  "http://$(minikube ip)/auth/login"
```

As rotas passam pelo Kong. A rota de login é `POST /auth/login`; use o usuário e a senha definidos em `scriptum-secrets`. Alternativamente, encaminhe o serviço Kong:

```bash
kubectl port-forward -n scriptum-staging svc/kong 8000:8000
```

## Dashboards e observabilidade

O **Kubernetes Dashboard do Minikube** mostra os recursos do cluster (Pods, Deployments, Events e consumo de recursos):

```bash
minikube dashboard
```

O comando abre o dashboard no navegador e fica executando no terminal. Mantenha esse terminal aberto. Para visualizar uso de CPU/memória, o addon `metrics-server` também precisa estar habilitado:

```bash
kubectl top pods -n scriptum-staging
```

O **Grafana** mostra métricas de JVM e requisições HTTP dos microsserviços, não os recursos do cluster Minikube. Inicie o encaminhamento:

```bash
kubectl port-forward -n scriptum-monitoring svc/grafana 3000:3000
```

Abra <http://localhost:3000>, entre com o usuário `admin` e a senha definida no Secret `grafana-admin`. Importe [`jvm-quarkus-micrometer-metrics_rev6.json`](./jvm-quarkus-micrometer-metrics_rev6.json) em <http://localhost:3000/dashboard/import> e selecione o datasource **Prometheus**. Depois, no dashboard, selecione uma aplicação (`auth`, `note-manager` ou `ocr`) e uma instância nos filtros superiores.

Prometheus já é configurado como datasource. Para conferir se está coletando, em outro terminal:

```bash
kubectl port-forward -n scriptum-monitoring svc/prometheus 9090:9090
```

Abra <http://localhost:9090/targets>; os targets `auth`, `note-manager` e `ocr` devem estar `UP`. No Grafana, valores vazios nos painéis HTTP podem ocorrer até que a aplicação receba requisições. Para gerar tráfego, faça login em `/auth/login` ou acesse uma rota da API.

Para inspecionar logs:

```bash
kubectl logs -n scriptum-staging deployment/note-manager
kubectl logs -n scriptum-staging deployment/ocr
```

## Configuração e dados

Configurações não sensíveis ficam em ConfigMaps; senhas, usuários de serviço e a chave JWT ficam em Secrets. Os exemplos de Secrets contêm apenas marcadores de substituição e devem ser copiados e preenchidos localmente antes de aplicar. O segredo JWT compartilhado permite que o Auth assine tokens que o plugin JWT do Kong valida. Os dados de PostgreSQL e RabbitMQ, assim como séries do Prometheus e estado do Grafana, usam PVCs do Minikube.

As aplicações Quarkus expõem health checks em `/q/health` e métricas Prometheus em `/q/metrics`. Prometheus descobre os Pods anotados no namespace `scriptum-staging`. O dashboard usa essas métricas JVM/Micrometer.

## Remover

```bash
kubectl delete -k k8s
```

Excluir os namespaces também remove os PVCs e os dados persistidos do ambiente local.
