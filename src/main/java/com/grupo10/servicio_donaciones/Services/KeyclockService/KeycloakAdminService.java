package com.grupo10.servicio_donaciones.Services.KeyclockService;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

@Service
@RequiredArgsConstructor
public class KeycloakAdminService {

    private final RestTemplate restTemplate = new RestTemplate();

    @Value("${keycloak.server-url:http://localhost:8080}")
    private String keycloakServerUrl;

    @Value("${keycloak.realm:donatrack}")
    private String realm;

    @Value("${keycloak.admin.client-id:admin-cli}")
    private String adminClientId;

    @Value("${keycloak.admin.username:admin}")
    private String adminUsername;

    @Value("${keycloak.admin.password:admin}")
    private String adminPassword;

    public String obtenerTokenServicios() {
        String tokenUrl = keycloakServerUrl + "/realms/" + realm + "/protocol/openid-connect/token";
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);

        MultiValueMap<String, String> body = new LinkedMultiValueMap<>();
        body.add("client_id", adminClientId);
        body.add("grant_type", "password");
        body.add("username", adminUsername);
        body.add("password", adminPassword);

        HttpEntity<MultiValueMap<String, String>> request = new HttpEntity<>(body, headers);
        ResponseEntity<Map> response = restTemplate.postForEntity(tokenUrl, request, Map.class);

        return (String) response.getBody().get("access_token");
    }

    public String obtenerAdminToken() {
        String tokenUrl = keycloakServerUrl + "/realms/master/protocol/openid-connect/token";

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);

        MultiValueMap<String, String> body = new LinkedMultiValueMap<>();
        body.add("client_id", adminClientId);
        body.add("grant_type", "password");
        body.add("username", adminUsername);
        body.add("password", adminPassword);

        HttpEntity<MultiValueMap<String, String>> request = new HttpEntity<>(body, headers);
        ResponseEntity<Map> response = restTemplate.postForEntity(tokenUrl, request, Map.class);

        return (String) response.getBody().get("access_token");
    }

    public void crearUsuarioEnKeycloak(String email, String password, String rol) {
        String adminToken = obtenerAdminToken();
        String usersUrl = keycloakServerUrl + "/admin/realms/" + realm + "/users";

        // Estructura del JSON que exige Keycloak
        Map<String, Object> userJson = new HashMap<>();
        userJson.put("username", email);
        userJson.put("email", email);
        userJson.put("enabled", true);
        userJson.put("emailVerified", true);

        // Credenciales (Contraseña)
        Map<String, Object> credential = new HashMap<>();
        credential.put("type", "password");
        credential.put("value", password);
        credential.put("temporary", true);
        userJson.put("credentials", List.of(credential));

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(adminToken);

        HttpEntity<Map<String, Object>> request = new HttpEntity<>(userJson, headers);

        restTemplate.postForEntity(usersUrl, request, String.class);
        asignarRolAUsuario(email, rol, adminToken);
    }

    private void asignarRolAUsuario(String email, String nombreRol, String adminToken) {
        try {
            String rolLimpio = nombreRol.replace("ROLE_", "");

            String searchUserUrl = keycloakServerUrl + "/admin/realms/" + realm + "/users?username=" + email;
            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(adminToken);
            HttpEntity<Void> request = new HttpEntity<>(headers);

            ResponseEntity<List> userResponse = restTemplate.exchange(searchUserUrl, HttpMethod.GET, request, List.class);
            if (userResponse.getBody() == null || userResponse.getBody().isEmpty()) return;

            Map<String, Object> usuario = (Map<String, Object>) userResponse.getBody().get(0);
            String userId = (String) usuario.get("id");

            String getRoleUrl = keycloakServerUrl + "/admin/realms/" + realm + "/roles/" + rolLimpio;
            ResponseEntity<Map> roleResponse = restTemplate.exchange(getRoleUrl, HttpMethod.GET, request, Map.class);
            Map<String, Object> roleMap = roleResponse.getBody();

            String addRoleUrl = keycloakServerUrl + "/admin/realms/" + realm + "/users/" + userId + "/role-mappings/realm";
            HttpEntity<List<Map<String, Object>>> addRoleRequest = new HttpEntity<>(List.of(roleMap), headers);
            restTemplate.postForEntity(addRoleUrl, addRoleRequest, String.class);

        } catch (Exception e) {
            System.err.println("No se pudo asignar el rol en Keycloak: " + e.getMessage());
        }
    }


    // SACAR ESTO DESPUES!!!
    public String borrarTodosLosUsuariosExceptoAdminYChofer() {
        String adminToken = obtenerAdminToken();
        String usersUrl = keycloakServerUrl + "/admin/realms/" + realm + "/users?max=500";

        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(adminToken);
        HttpEntity<Void> request = new HttpEntity<>(headers);

        AtomicInteger totalBorrados = new AtomicInteger(0);
        int borradosEnEstaPagina;

        do {
            // 1. Obtener lote de usuarios de Keycloak
            ResponseEntity<List> response = restTemplate.exchange(usersUrl, HttpMethod.GET, request, List.class);
            List<Map<String, Object>> usuarios = response.getBody();

            if (usuarios == null || usuarios.isEmpty()) {
                break;
            }

            // 2. Filtrar únicamente a los usuarios que NO son ni admin ni chofer
            List<Map<String, Object>> usuariosABorrar = usuarios.stream()
                    .filter(u -> {
                        String uname = (String) u.get("username");
                        String email = (String) u.get("email");
                        boolean esAdmin = "admin".equalsIgnoreCase(uname) || (email != null && email.toLowerCase().contains("admin"));
                        boolean esChofer = "chofer".equalsIgnoreCase(uname) || (email != null && email.toLowerCase().contains("chofer"));
                        return !esAdmin && !esChofer;
                    })
                    .toList();

            borradosEnEstaPagina = usuariosABorrar.size();

            if (borradosEnEstaPagina > 0) {
                // 3. Ejecutar borrado en paralelo con 30 hilos simultáneos
                ExecutorService executor = Executors.newFixedThreadPool(30);

                List<CompletableFuture<Void>> futures = usuariosABorrar.stream()
                        .map(usuario -> CompletableFuture.runAsync(() -> {
                            String id = (String) usuario.get("id");
                            String deleteUrl = keycloakServerUrl + "/admin/realms/" + realm + "/users/" + id;
                            try {
                                restTemplate.exchange(deleteUrl, HttpMethod.DELETE, request, Void.class);
                                totalBorrados.incrementAndGet();
                            } catch (Exception ignored) {
                                // Ignora fallos individuales y continúa con el resto
                            }
                        }, executor))
                        .toList();

                CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();
                executor.shutdown();
            }

            // Repite la consulta mientras sigan apareciendo usuarios para borrar
        } while (borradosEnEstaPagina > 0);

        return "¡Limpieza total completada! Se eliminaron " + totalBorrados.get() + " usuarios. Solo quedaron 'admin' y 'chofer'.";
    }
}