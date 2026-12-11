package com.fitcore.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.fitcore.dto.business.ClassRequest;
import com.fitcore.dto.business.ClassResponse;
import com.fitcore.model.ClasaGroup;
import com.fitcore.repository.ClasaGroupRepository;
import com.fitcore.repository.RezervareRepository;
import com.fitcore.security.BusinessRequests;
import com.fitcore.security.ResourceAccess;
import com.fitcore.membership.MembershipCatalogueEvents.ClassesChanged;
import org.springframework.context.ApplicationEventPublisher;

@Service
public class ClasaGroupService {
    @Autowired private ClasaGroupRepository clasaGroupRepository;
    @Autowired private RezervareRepository rezervareRepository;
    @Autowired private ResourceAccess access;
    @Autowired private BusinessRequests requests;
    @Autowired private ApplicationEventPublisher events;

    public List<ClassResponse> getAllClases() {
        access.currentId();
        return clasaGroupRepository.findAll().stream().map(ClassResponse::from).toList();
    }
    public List<ClassResponse> getClasesByTrainer(Long trainerId) {
        access.currentId(); requests.id(trainerId);
        return clasaGroupRepository.findByTrainerId(trainerId).stream().map(ClassResponse::from).toList();
    }
    public long countClassesByTrainer(Long trainerId) {
        access.requireOwn("ANTRENOR", trainerId);
        return clasaGroupRepository.countByTrainerId(trainerId);
    }
    public List<ClasaGroup> getUpcomingClassesByTrainer(Long trainerId) {
        access.requireOwn("ANTRENOR", trainerId);
        return clasaGroupRepository.findByTrainerIdAndDataOraAfter(trainerId, LocalDateTime.now());
    }
    public List<ClasaGroup> getClasesByTrainerToday(Long trainerId) {
        access.requireOwn("ANTRENOR", trainerId);
        return clasaGroupRepository.findByTrainerIdAndDate(trainerId, LocalDate.now());
    }
    public List<ClasaGroup> getClassesByTrainer(Long trainerId) {
        access.requireOwn("ANTRENOR", trainerId);
        return clasaGroupRepository.findByTrainerId(trainerId);
    }
    public List<ClasaGroup> getClassesByTrainerAndDate(Long trainerId, LocalDate date) {
        access.requireOwn("ANTRENOR", trainerId);
        return clasaGroupRepository.findByTrainerIdAndDate(trainerId, date);
    }
    @Transactional
    public ClassResponse createClasa(ClassRequest request) {
        Long trainerId = access.requireRole("ANTRENOR");
        requests.validate(request);
        var clasa = new ClasaGroup();
        clasa.setTip(request.getTip()); clasa.setDataOra(request.getDataOra());
        clasa.setCapacitateMaxima(request.getCapacitateMaxima());
        clasa.setLocuriDisponibile(clasa.getCapacitateMaxima());
        clasa.setTrainerId(trainerId);
        var response = ClassResponse.from(clasaGroupRepository.save(clasa));
        events.publishEvent(new ClassesChanged());
        return response;
    }
    @Transactional
    public ClassResponse updateClasa(Long id, ClassRequest details) {
        var clasa = ownedClass(id);
        requests.validate(details);
        clasa.setTip(details.getTip());
        clasa.setDataOra(details.getDataOra());
        if (!clasa.getCapacitateMaxima().equals(details.getCapacitateMaxima())) {
            int occupied = Math.max(clasa.getCapacitateMaxima() - clasa.getLocuriDisponibile(),
                    rezervareRepository.countByClasaId(id));
            if (details.getCapacitateMaxima() < occupied) throw new BusinessRuleException("RESOURCE_CONFLICT", 409);
            clasa.setCapacitateMaxima(details.getCapacitateMaxima());
            clasa.setLocuriDisponibile(details.getCapacitateMaxima() - occupied);
        }
        var response = ClassResponse.from(clasaGroupRepository.save(clasa));
        events.publishEvent(new ClassesChanged());
        return response;
    }
    @Transactional
    public void deleteClasa(Long id) {
        var clasa = ownedClass(id);
        clasaGroupRepository.delete(clasa);
        events.publishEvent(new ClassesChanged());
    }
    private ClasaGroup ownedClass(Long id) {
        access.requireRole("ANTRENOR");
        clasaGroupRepository.lockForMutation(id);
        var clasa = clasaGroupRepository.findById(id).orElseThrow(ResourceAccess::denied);
        access.requireOwn("ANTRENOR", clasa.getTrainerId());
        return clasa;
    }
}
