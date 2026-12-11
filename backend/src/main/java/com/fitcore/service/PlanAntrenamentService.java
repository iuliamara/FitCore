package com.fitcore.service;

import com.fitcore.security.BusinessRequests;
import com.fitcore.security.ResourceAccess;
import org.springframework.transaction.annotation.Transactional;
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
    @Autowired private com.fitcore.membership.MembershipEligibility eligibility;
    @Autowired private ResourceAccess access;
    @Autowired private BusinessRequests requests;

    @Autowired
    private PlanAntrenamentRepository planAntrenamentRepository;

    @Autowired
    private ClientRepository clientRepository;

    @Autowired
    private AntrenorService antrenorService;

    @Autowired
    private ColaborareRepository colaborareRepository;

    @Transactional
    public PlanAntrenament createPlan(PlanAntrenamentRequest request) {
        Long trainerId = access.requireRole("ANTRENOR");
        requests.validate(request);

        boolean hasActiveCollab = colaborareRepository
                .existsByTrainerIdAndClientIdAndStatus(trainerId, request.getClientId(), "accepted");
        if (!hasActiveCollab) {
            throw ResourceAccess.denied();
        }
        eligibility.require(request.getClientId(), com.fitcore.model.Entitlement.PERSONALIZED_TRAINING_PROGRAM);

        Client client = clientRepository.findById(request.getClientId())
                .orElseThrow(ResourceAccess::denied);

        Antrenor trainer = antrenorService.getAntrenorById(trainerId)
                .orElseThrow(ResourceAccess::denied);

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
        access.requireOwn("ANTRENOR", trainerId);
        return planAntrenamentRepository.findByAntrenorId(trainerId);
    }

    public PlanAntrenament getActivePlanForClient(Long clientId) {
        access.requireOwn("CLIENT", clientId);
        eligibility.require(clientId, com.fitcore.model.Entitlement.PERSONALIZED_TRAINING_PROGRAM);
        return planAntrenamentRepository.findFirstByClientIdAndStatusOrderByDataCreareDescIdDesc(clientId, "Activ")
                .orElse(null);
    }
}
