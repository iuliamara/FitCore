package com.fitcore.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.fitcore.model.ClasaGroup;
import com.fitcore.repository.ClasaGroupRepository;

@Service
public class ClasaGroupService {

    @Autowired
    private ClasaGroupRepository clasaGroupRepository;

    public List<ClasaGroup> getAllClases() {
        return clasaGroupRepository.findAll();
    }

    public List<ClasaGroup> getClasesByTrainer(Long trainerId) {
        return clasaGroupRepository.findByTrainerId(trainerId);
    }

    public long countClassesByTrainer(Long trainerId) {
        return clasaGroupRepository.countByTrainerId(trainerId);
    }

    public List<ClasaGroup> getUpcomingClassesByTrainer(Long trainerId) {
        return clasaGroupRepository.findByTrainerIdAndDataOraAfter(trainerId, LocalDateTime.now());
    }

    public List<ClasaGroup> getClasesByTrainerToday(Long trainerId) {
        return clasaGroupRepository.findByTrainerIdAndDate(trainerId, LocalDate.now());
    }

    public List<ClasaGroup> getClassesByTrainer(Long trainerId) {
        return clasaGroupRepository.findByTrainerId(trainerId);
    }

    public List<ClasaGroup> getClassesByTrainerAndDate(Long trainerId, LocalDate date) {
        return clasaGroupRepository.findByTrainerIdAndDate(trainerId, date);
    }

    public ClasaGroup createClasa(ClasaGroup clasa) {
        clasa.setLocuriDisponibile(clasa.getCapacitateMaxima());
        return clasaGroupRepository.save(clasa);
    }

    public ClasaGroup updateClasa(Long id, ClasaGroup details) {
        return clasaGroupRepository.findById(id)
            .map(clasa -> {
                clasa.setTip(details.getTip());
                clasa.setDataOra(details.getDataOra());
                clasa.setCapacitateMaxima(details.getCapacitateMaxima());
                clasa.setTrainerId(details.getTrainerId());
                if (clasa.getLocuriDisponibile() == null) {
                    clasa.setLocuriDisponibile(details.getCapacitateMaxima());
                } else if (!clasa.getCapacitateMaxima().equals(details.getCapacitateMaxima())) {
                    int booked = clasa.getCapacitateMaxima() - clasa.getLocuriDisponibile();
                    clasa.setLocuriDisponibile(Math.max(0, details.getCapacitateMaxima() - booked));
                }
                return clasaGroupRepository.save(clasa);
            })
            .orElseThrow(() -> new RuntimeException("Clasa nu a fost găsită cu id-ul: " + id));
    }

    public void deleteClasa(Long id) {
        clasaGroupRepository.deleteById(id);
    }
}
