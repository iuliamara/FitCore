package com.fitcore.demo;

import com.fitcore.config.DemoProperties;
import com.fitcore.model.*;
import jakarta.persistence.EntityManager;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.nio.charset.StandardCharsets;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Component
@Profile("demo")
@ConditionalOnProperty(name = "fitcore.demo.enabled", havingValue = "true")
public class DemoDataInitializer implements ApplicationRunner {
    private static final Logger LOG = LoggerFactory.getLogger(DemoDataInitializer.class);
    private final EntityManager entities;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final DemoProperties properties;
    private final Clock clock;
    private final PasswordEncoder encoder;

    public DemoDataInitializer(EntityManager entities, JdbcTemplate jdbc,
            PlatformTransactionManager manager, DemoProperties properties, Clock clock, PasswordEncoder encoder) {
        this.entities = entities;
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(manager);
        this.properties = properties;
        this.clock = clock;
        this.encoder = encoder;
    }

    @Override
    public void run(ApplicationArguments arguments) {
        transaction.executeWithoutResult(status -> {
            if (jdbc.queryForObject("SELECT count(*) FROM demo_seed_history", Integer.class) > 0) {
                LOG.info("Demo fixtures already initialized; preserving existing records.");
                return;
            }
            if (properties.password() == null || properties.password().isBlank()
                    || properties.password().codePointCount(0, properties.password().length()) < 12
                    || properties.password().getBytes(StandardCharsets.UTF_8).length > 72) {
                throw new IllegalStateException("Set a disposable FITCORE_DEMO_PASSWORD of at least 12 characters and at most 72 UTF-8 bytes.");
            }
            if (properties.days() < 1 || properties.days() > 365) {
                throw new IllegalStateException("FITCORE_DEMO_DAYS must be between 1 and 365.");
            }
            for (String table : List.of("users", "tipuri_abonament", "clase_grup",
                    "abonamente_clienti", "rezervari", "colaborari", "plan_antrenament", "exercitiu")) {
                if (jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class) != 0) {
                    throw new IllegalStateException("Demo initialization requires empty domain tables; no existing data will be replaced.");
                }
            }
            LocalDate day = LocalDate.now(clock);
            seed(day);
            entities.flush();
            jdbc.update("INSERT INTO demo_seed_history(version, reference_date, days, created_at) VALUES (1, ?, ?, ?)",
                    Date.valueOf(day), properties.days(), Timestamp.valueOf(day.atStartOfDay()));
            LOG.info("Disposable local demo fixtures initialized with encoded credentials.");
        });
    }

    private void seed(LocalDate day) {
        Antrenor first = trainer("trainer.one@example.test", "Demo Trainer One", "Forță și mobilitate");
        Antrenor second = trainer("trainer.two@example.test", "Demo Trainer Two", "Cycling și cardio");
        Client active = client("member.active@example.test", "Demo Active Member", 75, 178, "masa");
        Client pending = client("member.pending@example.test", "Demo Coaching Member", 64, 169, "tonifiere");
        Client basic = client("member.basic@example.test", "Demo Basic Member", 82, 182, "conditie");
        Client expired = client("member.expired@example.test", "Demo Expired Member", 70, 172, "slabire");
        Staff admin = new Staff();
        account(admin, "admin@example.test", "Demo Administrator", "ADMIN");
        admin.setNivelAcces("ADMIN");
        entities.persist(admin);

        // Append the no-membership account after existing IDs 1..7.
        client("member.none@example.test", "Demo No Membership", 72, 175, "tonifiere");
        TipAbonament basicOffer = offer("Basic", 10000L, 30, "Acces sală", true, java.util.Set.of(Entitlement.GYM_ACCESS));
        TipAbonament fullOffer = offer("Full", 45000L, 90, "Acces sală, Clase de grup", true,
                java.util.Set.of(Entitlement.GYM_ACCESS, Entitlement.GROUP_CLASS_BOOKING));
        TipAbonament vipOffer = offer("VIP Annual", 180000L, 365, "Acces sală, Clase de grup, Antrenor personal", true,
                java.util.EnumSet.allOf(Entitlement.class));
        TipAbonament archived = offer("Archived Demo Offer", 8000L, 30, "Ofertă istorică demonstrativă", false,
                java.util.Set.of(Entitlement.GYM_ACCESS));
        membership(active, vipOffer, day, true);
        membership(pending, vipOffer, day, true);
        membership(basic, basicOffer, day, true);
        membership(expired, fullOffer, day.minusDays(91), true);
        membership(active, archived, day.minusDays(60), false);

        collaboration(active, first, "accepted", day.atTime(9, 0));
        collaboration(pending, second, "accepted", day.atTime(9, 0));
        collaboration(pending, first, "pending", day.atTime(10, 0));
        collaboration(expired, second, "rejected", day.minusDays(4).atTime(9, 0));
        plan(active, first, "Forță", day, List.of("Genuflexiuni", "Împins la piept", "Ramat"));
        plan(pending, second, "Tonifiere", day, List.of("Fandări", "Presă umeri", "Ridicări pe vârfuri"));

        ClasaGroup past = group(first, "Pilates", day.minusDays(7).atTime(18, 0), 10, 9);
        reservation(expired, past, "arhivat");
        ClasaGroup recentPast = group(second, "Aerobic", day.minusDays(2).atTime(18, 0), 8, 7);
        reservation(expired, recentPast, "arhivat");
        // A year's daily fixtures keep a saved demo useful months later without
        // changing records or reseeding on restart.
        for (int i = 0; i < properties.days(); i++) {
            LocalDate date = day.plusDays(i);
            ClasaGroup available = group(first, i % 2 == 0 ? "Yoga" : "HIIT", date.atTime(20, 0), 12, 11);
            reservation(active, available, "activ");
            ClasaGroup full = group(second, "Cycling", date.atTime(18, 0), 2, 0);
            reservation(active, full, "activ");
            reservation(pending, full, "activ");
        }
    }

    private void account(User user, String email, String name, String role) {
        user.setEmail(email);
        user.setNume(name);
        user.setParola(encoder.encode(properties.password()));
        user.setRol(role);
    }

    private Client client(String email, String name, double weight, double height, String goal) {
        Client client = new Client();
        account(client, email, name, "CLIENT");
        client.setGreutate(weight);
        client.setInaltime(height);
        client.setObiectiv(goal);
        entities.persist(client);
        return client;
    }

    private Antrenor trainer(String email, String name, String specialization) {
        Antrenor trainer = new Antrenor();
        account(trainer, email, name, "ANTRENOR");
        trainer.setSpecializare(specialization);
        entities.persist(trainer);
        return trainer;
    }

    private TipAbonament offer(String name, long price, int days, String benefits, boolean active, java.util.Set<Entitlement> entitlements) {
        TipAbonament offer = new TipAbonament();
        offer.setDenumire(name);
        offer.setPretBani(price);
        offer.setEntitlements(entitlements);
        offer.setCreatLa(clock.millis());
        offer.setModificatLa(clock.millis());
        offer.setDurataZile(days);
        offer.setBeneficii(benefits);
        offer.setEsteActiv(active);
        entities.persist(offer);
        return offer;
    }

    private void membership(Client client, TipAbonament offer, LocalDate start, boolean active) {
        long begin = start.atStartOfDay(clock.getZone()).toInstant().toEpochMilli();
        long end = begin + java.time.Duration.ofDays(offer.getDurataZile()).toMillis();
        AbonamentClient membership = AbonamentClient.capture(client, offer, begin, end, begin, AbonamentClient.Sursa.DEMO_SEED);
        if (!active) { membership.setStare(AbonamentClient.Stare.ENDED); membership.setIncheiatLa(end); }
        entities.persist(membership);
    }

    private void collaboration(Client client, Antrenor trainer, String state, LocalDateTime created) {
        Colaborare collaboration = new Colaborare();
        collaboration.setClient(client);
        collaboration.setTrainer(trainer);
        collaboration.setStatus(state);
        collaboration.setCreatedAt(created);
        entities.persist(collaboration);
    }

    private void plan(Client client, Antrenor trainer, String type, LocalDate day, List<String> names) {
        PlanAntrenament plan = new PlanAntrenament();
        plan.setClient(client);
        plan.setAntrenor(trainer);
        plan.setTipPlan(type);
        plan.setDataCreare(day);
        plan.setStatus("Activ");
        List<Exercitiu> exercises = new ArrayList<>();
        for (String name : names) {
            Exercitiu exercise = new Exercitiu();
            exercise.setNume(name);
            exercise.setSerii(3);
            exercise.setRepetari(12);
            exercise.setPlan(plan);
            exercises.add(exercise);
        }
        plan.setExercitii(exercises);
        entities.persist(plan);
    }

    private ClasaGroup group(Antrenor trainer, String type, LocalDateTime time, int capacity, int available) {
        ClasaGroup group = new ClasaGroup();
        group.setTrainerId(trainer.getId());
        group.setTip(type);
        group.setDataOra(time);
        group.setCapacitateMaxima(capacity);
        group.setLocuriDisponibile(available);
        entities.persist(group);
        return group;
    }

    private void reservation(Client client, ClasaGroup group, String state) {
        Rezervare reservation = new Rezervare();
        reservation.setClient(client);
        reservation.setClasa(group);
        reservation.setStatus(state);
        entities.persist(reservation);
    }
}
