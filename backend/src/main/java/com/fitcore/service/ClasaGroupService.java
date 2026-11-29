package com.fitcore.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.fitcore.dto.business.ClassRequest;
import com.fitcore.dto.business.ClassResponse;
import com.fitcore.model.ClasaGroup;
import com.fitcore.repository.ClasaGroupRepository;
import com.fitcore.security.BusinessRequests;
import com.fitcore.security.ResourceAccess;

@Service
public class ClasaGroupService {
    @Autowired private ClasaGroupRepository clasaGroupRepository;
    @Autowired private ResourceAccess access;
    @Autowired private BusinessRequests requests;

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
    public ClassResponse createClasa(ClassRequest request) {
        Long trainerId = access.requireRole("ANTRENOR");
        requests.validate(request);
        var clasa = new ClasaGroup();
        clasa.setTip(request.getTip()); clasa.setDataOra(request.getDataOra());
        clasa.setCapacitateMaxima(request.getCapacitateMaxima());
        clasa.setLocuriDisponibile(clasa.getCapacitateMaxima());
        clasa.setTrainerId(trainerId);
        return ClassResponse.from(clasaGroupRepository.save(clasa));
    }
    public ClassResponse updateClasa(Long id, ClassRequest details) {
        var clasa = ownedClass(id);
        requests.validate(details);
        clasa.setTip(details.getTip());
        clasa.setDataOra(details.getDataOra());
        clasa.setCapacitateMaxima(details.getCapacitateMaxima());
        // Ownership stays unchanged. Preserve the existing capacity algorithm.
        if (clasa.getLocuriDisponibile() == null) {
            clasa.setLocuriDisponibile(details.getCapacitateMaxima());
        } else if (!clasa.getCapacitateMaxima().equals(details.getCapacitateMaxima())) {
            int booked = clasa.getCapacitateMaxima() - clasa.getLocuriDisponibile();
            clasa.setLocuriDisponibile(Math.max(0, details.getCapacitateMaxima() - booked));
        }
        return ClassResponse.from(clasaGroupRepository.save(clasa));
    }
    public void deleteClasa(Long id) {
        var clasa = ownedClass(id);
        clasaGroupRepository.delete(clasa);
    }
    private ClasaGroup ownedClass(Long id) {
        access.requireRole("ANTRENOR");
        var clasa = clasaGroupRepository.findById(id).orElseThrow(ResourceAccess::denied);
        access.requireOwn("ANTRENOR", clasa.getTrainerId());
        return clasa;
    }
}
