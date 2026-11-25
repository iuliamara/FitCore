package com.fitcore.service;

import com.fitcore.model.Rezervare;
import com.fitcore.repository.ClientRepository;
import com.fitcore.repository.ClasaGroupRepository;
import com.fitcore.repository.RezervareRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class RezervareService {

    @Autowired
    private RezervareRepository rezervareRepository;

    @Autowired
    private ClientRepository clientRepository;

    @Autowired
    private ClasaGroupRepository clasaGroupRepository;

    public List<Rezervare> getRezervariByUser(Long userId) {
        return rezervareRepository.findByClientId(userId);
    }

    public Rezervare createRezervare(Long clientId, Long clasaId) {
        var client = clientRepository.findById(clientId)
                .orElseThrow(() -> new RuntimeException("Clientul nu a fost găsit!"));
        var clasa = clasaGroupRepository.findById(clasaId)
                .orElseThrow(() -> new RuntimeException("Clasa nu a fost găsită!"));

        boolean alreadyBooked = rezervareRepository.findByClientId(clientId).stream()
                .anyMatch(r -> r.getClasa().getId().equals(clasaId));
        if (alreadyBooked) {
            throw new RuntimeException("Ești deja înscris la această clasă.");
        }

        if (clasa.getLocuriDisponibile() == null || clasa.getLocuriDisponibile() <= 0) {
            throw new RuntimeException("Clasa este deja completă.");
        }

        clasa.setLocuriDisponibile(clasa.getLocuriDisponibile() - 1);
        clasaGroupRepository.save(clasa);

        Rezervare rezervare = new Rezervare();
        rezervare.setClient(client);
        rezervare.setClasa(clasa);
        rezervare.setStatus("activ");
        return rezervareRepository.save(rezervare);
    }

    public void cancelRezervare(Long id) {
        Rezervare rezervare = rezervareRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Rezervarea nu există!"));

        var clasa = rezervare.getClasa();
        if (clasa != null) {
            clasa.setLocuriDisponibile((clasa.getLocuriDisponibile() == null ? 0 : clasa.getLocuriDisponibile()) + 1);
            clasaGroupRepository.save(clasa);
        }

        rezervareRepository.delete(rezervare);
    }
}