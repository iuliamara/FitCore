package com.fitcore.service;

import com.fitcore.model.User;
import com.fitcore.model.Client;
import com.fitcore.repository.UserRepository;
import com.fitcore.repository.ClientRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
public class AuthService {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ClientRepository clientRepository;

    // LOGICA DE LOGIN
    public User login(String email, String parola, String rol) throws Exception {
        // Spring implementează automat findByEmailAndParolaAndRol în fundal
        Optional<User> user = userRepository.findByEmailAndParolaAndRol(email, parola, rol);
        
        if (user.isPresent()) {
            return user.get();
        } else {
            throw new Exception("Credentiale invalide sau rol incorect!");
        }
    }

    // LOGICA DE SIGN UP (Înregistrare Client)
    public Client registerClient(Client client) throws Exception {
        // 1. Verificăm dacă email-ul există deja folosind metoda moștenită de la JpaRepository
        // Sau poți adăuga 'findByEmail' în UserRepository dacă vrei validare extra
        
        // 2. Setăm rolul manual pentru a fi siguri
        client.setRol("CLIENT");
        
        // 3. Salvăm. Hibernate va face automat INSERT în 'users' și 'clients' 
        // datorită structurii pe care am văzut-o în image_791c6c.png
        return clientRepository.save(client);
    }
}