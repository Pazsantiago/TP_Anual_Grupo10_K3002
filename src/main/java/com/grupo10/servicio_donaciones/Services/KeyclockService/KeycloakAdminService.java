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
    public String limpiarUsuariosExceptoAdminYChofer() {
        String adminToken = obtenerAdminToken(); // Reutiliza el token de admin que ya tenés implementado
        String usersUrl = keycloakServerUrl + "/admin/realms/" + realm + "/users?max=2000";

        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(adminToken);
        HttpEntity<Void> request = new HttpEntity<>(headers);

        // 1. Obtener la lista de usuarios desde Keycloak
        ResponseEntity<List> response = restTemplate.exchange(usersUrl, HttpMethod.GET, request, List.class);
        List<Map<String, Object>> usuarios = response.getBody();

        if (usuarios == null || usuarios.isEmpty()) {
            return "No se encontraron usuarios en Keycloak.";
        }

        int borrados = 0;
        for (Map<String, Object> usuario : usuarios) {
            String id = (String) usuario.get("id");
            String username = (String) usuario.get("username");
            String email = (String) usuario.get("email");

            // 2. Excluir a 'admin' y 'chofer'
            boolean esAdmin = "admin".equalsIgnoreCase(username) || (email != null && email.toLowerCase().contains("admin"));
            boolean esChofer = "chofer".equalsIgnoreCase(username) || (email != null && email.toLowerCase().contains("chofer"));

            if (!esAdmin && !esChofer) {
                String deleteUrl = keycloakServerUrl + "/admin/realms/" + realm + "/users/" + id;
                try {
                    restTemplate.exchange(deleteUrl, HttpMethod.DELETE, request, Void.class);
                    borrados++;
                } catch (Exception e) {
                    // Continúa borrando el resto si alguno falla
                }
            }
        }

        return "Limpieza completada exitosamente. Se borraron " + borrados + " usuarios y se conservaron 'admin' y 'chofer'.";
    }
}