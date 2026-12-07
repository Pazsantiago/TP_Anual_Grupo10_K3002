package utn.donatrack.donatrack_frontend.controller.donaciones;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import utn.donatrack.donatrack_frontend.client.dto.donaciones.response.DonacionAsignadaResponseDTO;
import utn.donatrack.donatrack_frontend.client.dto.donaciones.response.DonacionSegmentadaResponseDTO;
import utn.donatrack.donatrack_frontend.client.dto.donaciones.response.EntidadBeneficiariaResponseDTO;
import utn.donatrack.donatrack_frontend.services.AsignacionService;
import utn.donatrack.donatrack_frontend.services.DonacionService;
import utn.donatrack.donatrack_frontend.services.EntidadService;

import java.util.List;

@Controller
@RequestMapping("/asignaciones")
@RequiredArgsConstructor
public class AsignacionController {

    private final AsignacionService asignacionService;
    private final DonacionService donacionService;
    private final EntidadService entidadService;

    @GetMapping
    public String listarAsignadasPorEntidad(@RequestParam(value = "idEntidad", required = false) Long idEntidad, Model model) {
        List<EntidadBeneficiariaResponseDTO> entidades = List.of();
        try {
            List<EntidadBeneficiariaResponseDTO> res = entidadService.getAll();
            if (res != null) entidades = res;
        } catch (Exception e) {
            entidades = List.of(); // Manejo silencioso sin alerta falsa
        }
        model.addAttribute("entidades", entidades);
        model.addAttribute("idEntidadSeleccionada", idEntidad);

        List<DonacionAsignadaResponseDTO> asignadas = List.of();
        if (idEntidad != null) {
            try {
                List<DonacionAsignadaResponseDTO> resAsig = donacionService.getAsignadasPorEntidad(idEntidad);
                if (resAsig != null) asignadas = resAsig;
            } catch (Exception e) {
                model.addAttribute("error", "No se pudieron obtener las asignaciones de la entidad seleccionada.");
            }
        }

        model.addAttribute("asignaciones", asignadas);
        return "donaciones/asignadas";
    }

    @GetMapping("/nueva")
    public String vistaNuevaAsignacion(Model model) {
        List<EntidadBeneficiariaResponseDTO> entidades = List.of();
        try {
            List<EntidadBeneficiariaResponseDTO> res = entidadService.getAll();
            if (res != null) entidades = res;
        } catch (Exception e) {
            entidades = List.of();
        }
        model.addAttribute("entidades", entidades);

        List<DonacionSegmentadaResponseDTO> segmentadas = List.of();
        try {
            List<DonacionSegmentadaResponseDTO> resSeg = donacionService.getSegmentadasGraphQL(null, null, null, "EN_DEPOSITO");
            if (resSeg != null) segmentadas = resSeg;
        } catch (Exception e) {
            segmentadas = List.of();
        }
        model.addAttribute("segmentadasDisponibles", segmentadas);

        return "asignaciones/formulario";
    }

    @PostMapping("/nueva")
    public String crearAsignacion(@RequestParam("idEntidad") Long idEntidad,
                                  @RequestParam("idNecesidad") Long idNecesidad,
                                  @RequestParam("idDonacionSegmentada") Long idDonacionSegmentada,
                                  RedirectAttributes redirectAttributes) {
        try {
            asignacionService.asignarDonacionANecesidad(idEntidad, idNecesidad, idDonacionSegmentada);
            redirectAttributes.addFlashAttribute("exito", "¡Donación asignada con éxito a la necesidad!");
            return "redirect:/asignaciones?idEntidad=" + idEntidad;
        } catch (org.springframework.web.client.RestClientResponseException e) {
            String mensajeBackend = e.getResponseBodyAsString();
            redirectAttributes.addFlashAttribute("error", "No se pudo realizar la asignación: " + mensajeBackend);
            return "redirect:/asignaciones/nueva";
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("error", "Error inesperado al conectar con el servicio: " + e.getMessage());
            return "redirect:/asignaciones/nueva";
        }
    }

    @GetMapping("/agregar-segmentada")
    public String vistaAgregarSegmentada(@RequestParam(value = "idDonacionAsignada", required = false) Long idDonacionAsignada, Model model) {
        model.addAttribute("idDonacionAsignada", idDonacionAsignada);

        List<DonacionSegmentadaResponseDTO> segmentadas = List.of();
        try {
            List<DonacionSegmentadaResponseDTO> resSeg = donacionService.getSegmentadasGraphQL(null, null, null, "EN_DEPOSITO");
            if (resSeg != null) segmentadas = resSeg;
        } catch (Exception e) {
            segmentadas = List.of();
        }
        model.addAttribute("segmentadasDisponibles", segmentadas);

        return "asignaciones/agregar-segmentada";
    }

    @PostMapping("/agregar-segmentada")
    public String agregarSegmentada(@RequestParam("idDonacionAsignada") Long idDonacionAsignada,
                                    @RequestParam("idDonacionSegmentada") Long idDonacionSegmentada,
                                    RedirectAttributes redirectAttributes) {
        try {
            if (idDonacionAsignada == null || idDonacionSegmentada == null) {
                redirectAttributes.addFlashAttribute("error", "Debe seleccionar una donación en depósito válida.");
                return "redirect:/asignaciones/agregar-segmentada?idDonacionAsignada=" + idDonacionAsignada;
            }
            asignacionService.agregarSegmentadaAAsignada(idDonacionAsignada, idDonacionSegmentada);
            redirectAttributes.addFlashAttribute("exito", "¡Donación agregada con éxito a la asignación existente!");
            return "redirect:/asignaciones";
        } catch (Exception e) {
            redirectAttributes.addFlashAttribute("error", "Error al agregar la donación: " + e.getMessage());
            return "redirect:/asignaciones/agregar-segmentada?idDonacionAsignada=" + idDonacionAsignada;
        }
    }
}