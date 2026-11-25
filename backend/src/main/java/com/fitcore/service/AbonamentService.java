package com.fitcore.service;

import com.fitcore.model.TipAbonament;
import com.fitcore.model.AbonamentClient;
import com.fitcore.model.Client;
import com.fitcore.repository.ClientRepository;
import com.fitcore.repository.TipAbonamentRepository;
import com.fitcore.repository.AbonamentClientRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;

@Service
public class AbonamentService {

    @Autowired
    private TipAbonamentRepository tipAbonamentRepository;

    @Autowired
    private AbonamentClientRepository abonamentClientRepository;

    @Autowired
    private ClientRepository clientRepository;

    // 1. Returnează toate tipurile de abonament (pentru a le afișa în prețuri)
    public List<TipAbonament> getAllTipuri() {
        return tipAbonamentRepository.findAll();
    }

    // 2. Activează un abonament pentru un client
     public AbonamentClient activeazaAbonament(Long clientId, Long tipAbonamentId) {
        // 1. Găsim obiectele întregi (nu doar ID-urile)
        Client c = clientRepository.findById(clientId).orElseThrow();
        TipAbonament t = tipAbonamentRepository.findById(tipAbonamentId).orElseThrow();

        // 2. Dezactivăm toate abonamentele active ale clientului
        List<AbonamentClient> abonamenteActive = abonamentClientRepository.findByClientIdAndEsteActivTrueOrderByDataActivareDesc(clientId);
        for (AbonamentClient abonament : abonamenteActive) {
            abonament.setEsteActiv(false);
            abonamentClientRepository.save(abonament);
        }

        // 3. Creăm noul abonament activ
        AbonamentClient nou = new AbonamentClient();
        nou.setClient(c); // Mapare obiectuală
        nou.setTip(t);    // Mapare obiectuală
        nou.setDataActivare(LocalDate.now());
        nou.setDataExpirare(LocalDate.now().plusDays(t.getDurataZile()));
        nou.setEsteActiv(true);

        return abonamentClientRepository.save(nou);
    }
    // 3. Verifică abonamentul activ al unui client
    public List<AbonamentClient> getAbonamenteClient(Long clientId) {
        return abonamentClientRepository.findByClientId(clientId);
    }

    // 4. Returnează abonamentul activ al unui client (cel mai recent activ)
    public AbonamentClient getAbonamentActiv(Long clientId) {
        List<AbonamentClient> abonamente = abonamentClientRepository.findByClientIdAndEsteActivTrueOrderByDataActivareDesc(clientId);
        return abonamente.isEmpty() ? null : abonamente.get(0);
    }

    public TipAbonament updateTipAbonament(Long id, TipAbonament details) {
        return tipAbonamentRepository.findById(id)
            .map(tip -> {
                tip.setDenumire(details.getDenumire());
                tip.setPret(details.getPret());
                tip.setDurataZile(details.getDurataZile());
                tip.setBeneficii(details.getBeneficii());
                if (details.getEsteActiv() != null) {
                    tip.setEsteActiv(details.getEsteActiv());
                }
                return tipAbonamentRepository.save(tip);
            })
            .orElseThrow(() -> new RuntimeException("Tipul de abonament nu a fost găsit cu id-ul: " + id));
    }

    public TipAbonament addTipAbonament(TipAbonament tip) {
        if (tip.getDenumire() == null || tip.getDenumire().isEmpty()) {
            throw new RuntimeException("Denumirea este obligatorie!");
        }
        if (tip.getPret() == null || tip.getPret() < 0) {
            throw new RuntimeException("Prețul trebuie să fie valid și pozitiv!");
        }
        if (tip.getDurataZile() == null || tip.getDurataZile() <= 0) {
            throw new RuntimeException("Durata trebuie să fie un număr pozitiv!");
        }
        if (tip.getEsteActiv() == null) {
            tip.setEsteActiv(true);
        }
        return tipAbonamentRepository.save(tip);
    }

    public TipAbonament activeazaTip(Long id) {
        return tipAbonamentRepository.findById(id)
            .map(tip -> {
                tip.setEsteActiv(true);
                return tipAbonamentRepository.save(tip);
            })
            .orElseThrow(() -> new RuntimeException("Tipul de abonament nu a fost găsit!"));
    }

    public TipAbonament arhiveazaTip(Long id) {
    return tipAbonamentRepository.findById(id)
        .map(tip -> {
            tip.setEsteActiv(false); // Aceasta este "arhivarea"
            return tipAbonamentRepository.save(tip);
        })
        .orElseThrow(() -> new RuntimeException("Tipul de abonament nu a fost găsit!"));
}

   
}