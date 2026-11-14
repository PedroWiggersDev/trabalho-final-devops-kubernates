package br.com.scriptum.resource;

import io.smallrye.jwt.build.Jwt;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;

@Path("/auth")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class AuthResource {

    @ConfigProperty(name = "jwt.secret.key")
    String secret;

    @ConfigProperty(name = "jwt.issuer")
    String issuer;

    @ConfigProperty(name = "auth.admin.username")
    String adminUsername;

    @ConfigProperty(name = "auth.admin.password")
    String adminPassword;

    public static class LoginRequest {
        public String usuario;
        public String senha;
    }

    @POST
    @Path("/login")
    public Response login(LoginRequest request) {
        if (request != null
                && adminUsername.equals(request.usuario)
                && adminPassword.equals(request.senha)) {
            
            SecretKey key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");

           
            String token = Jwt.issuer(issuer)
                              .upn(request.usuario) 
                              .claim("role", "admin") 
                              .jws()
                              .sign(key); 

            
            return Response.ok("{\"token\":\"" + token + "\"}").build();
        }

        return Response.status(Response.Status.UNAUTHORIZED).entity("Usuário ou senha errados!").build();
    }
}