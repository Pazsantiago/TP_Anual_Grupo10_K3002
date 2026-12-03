package org.example.coladenotificaciones.Controllers;

import lombok.extern.slf4j.Slf4j;
import org.example.coladenotificaciones.Services.MensajesService;
import org.example.coladenotificaciones.domain.NotificacionRequestDTO;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Slf4j
@RestController
@RequestMapping("/mensajes")
public class MensajesController {
    private final MensajesService mensajesService;
    public MensajesController(MensajesService mensajesService) {
        this.mensajesService = mensajesService;
    }

    @PostMapping("")
    public ResponseEntity<?> capturarMensaje(@RequestBody NotificacionRequestDTO mensaje){
        log.info("Se recibio el siguiente mensaje para ser notificado '{}'", mensaje);
        mensajesService.guardarMensaje(mensaje);
        mensajesService.enviarMensajes();
        var result = ResponseEntity.ok().build();
        log.info("Se ha realizado el procesamiento interno de la notificaicón");
        return result;
    }


}
