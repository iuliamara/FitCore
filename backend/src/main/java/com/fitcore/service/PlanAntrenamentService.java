package com.fitcore.service;

import com.fitcore.dto.ExercitiuRequest;
import com.fitcore.dto.PlanAntrenamentRequest;
import com.fitcore.model.Antrenor;
import com.fitcore.model.Client;
import com.fitcore.model.Exercitiu;
import com.fitcore.model.PlanAntrenament;
import com.fitcore.repository.ColaborareRepository;
import com.fitcore.repository.ClientRepository;
import com.fitcore.repository.PlanAntrenamentRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class PlanAntrenamentService {

    @Autowired
    private PlanAntrenamentRepository planAntrenamentRepository;

    @Autowired
    private ClientRepository clientRepository;

    @Autowired
    private AntrenorService antrenorService;

    @Autowired
    private ColaborareRepository colaborareRepository;

    public PlanAntrenament createPlan(PlanAntrenamentRequest request) {
        if (request.getExercitii() == null || request.getExercitii().isEmpty()) {
            throw new RuntimeException("Trebuie adăugat cel puțin un exercițiu.");
        }

        boolean hasActiveCollab = colaborareRepository
                .existsByTrainerIdAndClientIdAndStatus(request.getTrainerId(), request.getClientId(), "accepted");
        if (!hasActiveCollab) {
            throw new RuntimeException("Trebuie să existe o colaborare activă între antrenor și client.");
        }

        Client client = clientRepository.findById(request.getClientId())
                .orElseThrow(() -> new RuntimeException("Clientul nu a fost găsit."));

        Antrenor trainer = antrenorService.getAntrenorById(request.getTrainerId())
                .orElseThrow(() -> new RuntimeException("Antrenorul nu a fost găsit."));

        PlanAntrenament plan = new PlanAntrenament();
        plan.setClient(client);
        plan.setAntrenor(trainer);
        plan.setDataCreare(LocalDate.now());
        plan.setStatus("Activ");
        plan.setTipPlan(request.getTipPlan());

        List<Exercitiu> exercitii = request.getExercitii().stream().map(req -> {
            Exercitiu exercițiu = new Exercitiu();
            exercițiu.setNume(req.getNume());
            exercițiu.setSerii(req.getSerii());
            exercițiu.setRepetari(req.getRepetari());
            exercițiu.setPlan(plan);
            return exercițiu;
        }).collect(Collectors.toList());

        plan.setExercitii(exercitii);
        return planAntrenamentRepository.save(plan);
    }

    public List<PlanAntrenament> getPlansForTrainer(Long trainerId) {
        return planAntrenamentRepository.findByAntrenorId(trainerId);
    }

    public PlanAntrenament getActivePlanForClient(Long clientId) {
        return planAntrenamentRepository.findFirstByClientIdAndStatusOrderByDataCreareDesc(clientId, "Activ")
                .orElse(null);
    }
}
