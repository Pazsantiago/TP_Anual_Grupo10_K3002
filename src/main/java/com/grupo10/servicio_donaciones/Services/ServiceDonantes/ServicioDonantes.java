package com.grupo10.servicio_donaciones.Services.ServiceDonantes;

import com.grupo10.servicio_donaciones.Services.KeyclockService.KeycloakAdminService;
import com.grupo10.servicio_donaciones.comunicador.Comunicador;
import com.grupo10.servicio_donaciones.donaciones.dominio.Importador.Importador;
import com.grupo10.servicio_donaciones.donaciones.dominio.categoria.Categoria;
import com.grupo10.servicio_donaciones.donaciones.dominio.donante.Donante;
import com.grupo10.servicio_donaciones.donaciones.dominio.donante.PersonaHumana;
import com.grupo10.servicio_donaciones.donaciones.dominio.donante.PersonaJuridica;
import com.grupo10.servicio_donaciones.donaciones.mensajes.TipoEvento;
import com.grupo10.servicio_donaciones.repositorios.RepoCategorias;
import com.grupo10.servicio_donaciones.repositorios.RepoDonaciones;
import com.grupo10.servicio_donaciones.repositorios.RepoDonantes;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ServicioDonantes {
    private final Importador importadorCSV = Importador.GetInstance();
    private final RepoDonantes repoDonantes;
    private final RepoDonaciones repoDonaciones;
    private final RepoCategorias repoCategorias;
    @Qualifier("restClientIncentivos")
    private final RestClient restClientIncentivos;
    @Qualifier("restClientMensajes")
    private final RestClient restClientMensajes;
    private final Comunicador comunicador;
    private final KeycloakAdminService keycloakAdminService;

    public List<Donante> getAllPersonas() {
        log.info("Conectando a la BD para obtener la lista de todos los donantes...");
        List<Donante> result = repoDonantes.findAll();
        log.info("Lista de donantes recuperada con éxito de la BD.");
        return result;
    }

    public Donante obtenerPersonaPorDocumento(String tipoD, String doc) {
        log.info("Conectando a la BD para buscar donante por tipo de doc '{}' y número '{}'", tipoD, doc);
        Donante result = repoDonantes.findByDoc(tipoD, doc).orElse(null);
        log.info("Búsqueda de donante por documento en la BD finalizada.");
        return result;
    }

    public Donante obtenerPorId(Long id) {
        log.info("Conectando a la BD para buscar donante por ID: {}", id);
        Donante result = repoDonantes.findById(id).orElse(null);
        log.info("Búsqueda de donante por ID en la BD finalizada.");
        return result;
    }

    public Donante obtenerPorEmail(String email) {
        log.info("Conectando a la BD para buscar donante por correo: {}", email);
        Donante result = repoDonantes.buscarPorCorreoIgnoreCase(email).orElse(null);
        log.info("Búsqueda de donante por correo en la BD finalizada.");
        return result;
    }

    @Transactional
    public void setearCategorias(Donante persona) {
        persona.getDonaciones().forEach(d -> {
            d.getBienesDeEntrada().forEach(bien -> {
                log.info("Conectando a la BD para obtener referencia de categoría ID: {}", bien.getSubcategoria().getCategoria().getId());
                Categoria categoria = repoCategorias.getReferenceById(bien.getSubcategoria().getCategoria().getId());
                log.info("Referencia de categoría obtenida de la BD.");
                bien.getSubcategoria().setCategoria(categoria);
            });
        });
    }

    @Scheduled(cron = "0 0 0 * * *")
    public void revisarPresenciaEnPlataforma() {
        log.info("Conectando a la BD para consultar donantes e inactividad en la plataforma...");
        LocalDateTime limite = LocalDateTime.now().minusDays(20);
        repoDonantes.findAll().forEach(donante -> {
            if (donante.getUltimaInteraccion().isBefore(limite)) {
                String nombre = (donante.getPersona() instanceof PersonaHumana ph)
                        ? ph.getNombre()
                        : ((PersonaJuridica) donante.getPersona()).getRazonSocial();
                comunicador.comunicarMensaje(
                        nombre,
                        donante.obtenerContactoPredeterminado().getCorreoElectronico(),
                        donante.obtenerContactoPredeterminado().getTelefono(),
                        donante.obtenerContactoPredeterminado().getTipo(),
                        TipoEvento.DONANTE_INACTIVO, restClientMensajes);
            }
        });
        log.info("Revisión de presencia en plataforma finalizada.");
    }

    @Transactional
    public Donante createPersona(Donante persona) {
        persona.setUltimaInteraccion(LocalDateTime.now());
        log.info("Conectando a la BD para guardar el nuevo donante...");
        repoDonantes.save(persona);
        log.info("Donante guardado exitosamente en la BD.");
        comunicador.enviarDonante(persona, restClientIncentivos);
        return persona;
    }

    @Transactional
    private List<Donante> revisarDonantesRepetidos(List<Donante> donantes) {
        List<Donante> donantesAProcesar = new ArrayList<>();

        for (Donante donanteCSV : donantes) {
            String correo = donanteCSV.getMediosDeContacto().get(0).getCorreoElectronico();
            log.info("Conectando a la BD para verificar si el donante con correo '{}' ya existe...", correo);
            Optional<Donante> existenteEnDB = repoDonantes.buscarPorCorreoIgnoreCase(correo);

            if (existenteEnDB.isPresent()) {
                log.info("Donante con correo '{}' existente en BD. Preparando actualización...", correo);
                Donante donanteAActualizar = existenteEnDB.get();
                donanteAActualizar.setPersona(donanteCSV.getPersona());
                donanteAActualizar.setMediosDeContacto(donanteCSV.getMediosDeContacto());

                donantesAProcesar.add(donanteAActualizar); //UPDATE
            } else {
                log.info("Donante con correo '{}' nuevo en BD. Preparando inserción...", correo);
                donantesAProcesar.add(donanteCSV); //INSERT
            }
        }
        return donantesAProcesar;
    }

    @Transactional
    public void crearUsuarioKeycloak(Donante donante, String email) {
        String targetEmail = (email != null && !email.isBlank()) ? email : donante.obtenerContactoPredeterminado().getCorreoElectronico();
        String clave = "Tmp_" + UUID.randomUUID().toString().replace("-", "").substring(0, 10) + "!A9";

        log.info("Iniciando llamada al servicio Keycloak para crear usuario con email: {}", targetEmail);
        keycloakAdminService.crearUsuarioEnKeycloak(
                targetEmail,
                clave,
                "ROLE_DONANTE"
        );
        log.info("Usuario creado en el servicio Keycloak exitosamente para email: {}", targetEmail);

        //Avisar credencial a donante
        String nombre = (donante.getPersona() instanceof PersonaHumana ph)
                ? ph.getNombre()
                : ((PersonaJuridica) donante.getPersona()).getRazonSocial();
        comunicador.enviarCredenciales(
                clave,
                nombre,
                donante.obtenerContactoPredeterminado().getCorreoElectronico(),
                donante.obtenerContactoPredeterminado().getTelefono(),
                donante.obtenerContactoPredeterminado().getTipo(),
                TipoEvento.USUARIO_CREADO, restClientMensajes
        );
    }

    @Transactional
    public String importarCSV(MultipartFile archivo) {
        log.info("Conectando a la BD para consultar la cantidad actual de donantes...");
        Integer cantDonantesAnteriores = repoDonantes.findAll().size();
        List<Donante> importados = revisarDonantesRepetidos(importadorCSV.importarCsv(archivo));

        if (!importados.isEmpty()) {
            log.info("Conectando a la BD para guardar los donantes importados desde CSV...");
            this.repoDonantes.saveAll(importados);
            log.info("Donantes guardados en la BD con éxito.");

            for (Donante donante : importados) {
                crearUsuarioKeycloak(donante, donante.obtenerContactoPredeterminado().getCorreoElectronico());
                comunicador.enviarDonante(donante, restClientIncentivos);
            }

            log.info("Conectando a la BD para realizar conteo final de donantes...");
            long total = repoDonantes.count();
            log.info("Conteo finalizado. Total acumulado: {}", total);

            return "Archivo importado correctamente" +
                    " - Cantidad de registros creados: " + (total - cantDonantesAnteriores);
        }
        return "No se pudo importar el archivo";
    }

    @Transactional
    public Donante updateDonante(Long id, Donante updateDonante) {
        log.info("Conectando a la BD para buscar donante a actualizar ID: {}", id);
        Donante donante = repoDonantes.findById(id).orElse(null);
        log.info("Donante encontrado en BD. Actualizando atributos...");
        donante.setPersona(updateDonante.getPersona());
        donante.setUltimaInteraccion(LocalDateTime.now());
        donante.setMediosDeContacto(updateDonante.getMediosDeContacto());
        setearCategorias(donante);
        comunicador.enviarDonanteActualizado(donante, restClientIncentivos);
        log.info("Donante ID {} actualizado exitosamente en la BD.", id);
        return donante;
    }

    @Transactional
    public String deletePersona(Long id) {
        log.info("Conectando a la BD para buscar donante con donaciones ID: {}", id);
        Donante donante = repoDonantes.findByIdWithDonaciones(id).orElse(null);
        if (donante != null) {
            donante.desvincularRelaciones();
            log.info("Conectando a la BD para eliminar donante ID: {}", id);
            repoDonantes.delete(donante);
            log.info("Donante ID {} eliminado de la BD exitosamente.", id);
        }
        comunicador.avisarDonanteEliminado(id, restClientIncentivos);
        return "Donante borrado";
    }
}