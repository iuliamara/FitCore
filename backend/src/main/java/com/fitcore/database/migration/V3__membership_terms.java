package com.fitcore.database.migration;

import com.fitcore.membership.Money;
import java.sql.Connection;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

/** Rebuild only membership tables; preserve IDs, relationships and every historical row. */
public final class V3__membership_terms extends BaseJavaMigration {
    @Override public Integer getChecksum() { return 2026112901; }
    record Offer(long id, String name, long amount, int days, String description, boolean active, Set<String> codes) {}
    record Membership(long id, long client, long offer, long start, long end, boolean open) {}
    private static Set<String> legacyBenefits(String name) {
        // One-time legacy tier mapping, never a runtime eligibility rule.
        return switch (name.strip().toLowerCase(Locale.ROOT)) {
            case "basic", "archived demo offer" -> Set.of("GYM_ACCESS");
            case "full" -> Set.of("GYM_ACCESS", "GROUP_CLASS_BOOKING");
            case "vip", "vip annual" -> Set.of("GYM_ACCESS", "GROUP_CLASS_BOOKING",
                    "PERSONAL_TRAINER_REQUEST", "PERSONALIZED_TRAINING_PROGRAM");
            default -> Set.of(); // Unknown terms require administrator review, not inferred privileges.
        };
    }
    private static long date(ResultSet rows, String column) throws Exception {
        Object value = rows.getObject(column);
        if (value instanceof Number number) return new java.math.BigDecimal(number.toString()).longValueExact();
        return LocalDate.parse(rows.getString(column)).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
    }
    @Override public void migrate(Context context) throws Exception {
        Connection connection = context.getConnection();
        long offerSequence=sequence(connection,"tipuri_abonament");
        long membershipSequence=sequence(connection,"abonamente_clienti");
        Map<Long, Offer> offers = new LinkedHashMap<>();
        List<Membership> memberships = new ArrayList<>();
        try (var sql = connection.createStatement(); var rows = sql.executeQuery("SELECT * FROM tipuri_abonament ORDER BY id")) {
            while (rows.next()) {
                long id = rows.getLong("id");
                long amount;
                try { amount = Money.legacyRonToBani(rows.getString("pret")); }
                catch (RuntimeException failure) { throw new IllegalStateException("V3 requires offline review of invalid offer price, ID " + id); }
                long days=rows.getLong("durata_zile");
                if (days<1 || days>Integer.MAX_VALUE) throw new IllegalStateException("V3 requires offline review of offer duration, ID " + id);
                offers.put(id, new Offer(id, rows.getString("denumire"), amount, (int)days,
                        rows.getString("beneficii"), rows.getInt("este_activ") == 1, legacyBenefits(rows.getString("denumire"))));
            }
        }
        try (var sql = connection.createStatement(); var rows = sql.executeQuery("SELECT * FROM abonamente_clienti ORDER BY id")) {
            while (rows.next()) {
                var membership = new Membership(rows.getLong("id"), rows.getLong("client_id"), rows.getLong("tip_id"),
                        date(rows, "data_activare"), date(rows, "data_expirare"), rows.getInt("este_activ") == 1);
                if (membership.start >= membership.end || !offers.containsKey(membership.offer))
                    throw new IllegalStateException("V3 requires offline review of invalid membership ID " + membership.id);
                for (var other : memberships) {
                    if (membership.open && other.open && membership.client == other.client
                            && membership.start < other.end && other.start < membership.end)
                        throw new IllegalStateException("V3 refuses conflicting open membership periods; review IDs " + other.id + " and " + membership.id);
                }
                memberships.add(membership);
            }
        }
        try (var sql = connection.createStatement()) {
            sql.execute("ALTER TABLE abonamente_clienti RENAME TO legacy_memberships_v3");
            sql.execute("ALTER TABLE tipuri_abonament RENAME TO legacy_offers_v3");
            sql.execute("""
                CREATE TABLE tipuri_abonament (
                  id INTEGER PRIMARY KEY AUTOINCREMENT,
                  denumire VARCHAR(255) NOT NULL CHECK(length(trim(denumire)) BETWEEN 1 AND 255),
                  pret_bani INTEGER NOT NULL CHECK(typeof(pret_bani)='integer' AND pret_bani BETWEEN 0 AND 999999999999),
                  moneda VARCHAR(255) NOT NULL CHECK(moneda='RON'),
                  durata_zile INTEGER NOT NULL CHECK(typeof(durata_zile)='integer' AND durata_zile>0),
                  beneficii VARCHAR(255),
                  este_activ INTEGER NOT NULL CHECK(este_activ IN (0,1)),
                  termeni_confirmati INTEGER NOT NULL CHECK(termeni_confirmati IN (0,1)),
                  creat_la INTEGER, modificat_la INTEGER,
                  CHECK(termeni_confirmati=0 OR pret_bani>0)
                )""");
            sql.execute("""
                CREATE TABLE abonamente_clienti (
                  id INTEGER PRIMARY KEY AUTOINCREMENT,
                  client_id INTEGER NOT NULL REFERENCES clients(id),
                  tip_id INTEGER NOT NULL REFERENCES tipuri_abonament(id),
                  inceput_la INTEGER NOT NULL CHECK(typeof(inceput_la)='integer'),
                  expira_la INTEGER NOT NULL CHECK(typeof(expira_la)='integer' AND expira_la>inceput_la),
                  incheiat_la INTEGER,
                  creat_la INTEGER,
                  stare VARCHAR(255) NOT NULL CHECK(stare IN ('OPEN','ENDED','REPLACED')),
                  sursa VARCHAR(255) NOT NULL CHECK(sursa IN ('LEGACY','DEMO_SEED','LOCAL_SIMULATION')),
                  termeni VARCHAR(255) NOT NULL CHECK(termeni IN ('CAPTURED','LEGACY_ESTIMATE')),
                  denumire_snapshot VARCHAR(255) NOT NULL,
                  beneficii_snapshot VARCHAR(255),
                  pret_bani_snapshot INTEGER CHECK(pret_bani_snapshot IS NULL OR (typeof(pret_bani_snapshot)='integer' AND pret_bani_snapshot BETWEEN 1 AND 999999999999)),
                  moneda_snapshot VARCHAR(255) NOT NULL CHECK(moneda_snapshot='RON'),
                  durata_zile_snapshot INTEGER NOT NULL CHECK(durata_zile_snapshot>0),
                  predecessor_id INTEGER UNIQUE REFERENCES abonamente_clienti(id),
                  CHECK((stare='OPEN' AND incheiat_la IS NULL) OR (stare<>'OPEN' AND incheiat_la IS NOT NULL
                    AND typeof(incheiat_la)='integer' AND incheiat_la BETWEEN inceput_la AND expira_la)),
                  CHECK((sursa='LEGACY' AND termeni='LEGACY_ESTIMATE' AND pret_bani_snapshot IS NULL)
                     OR (sursa<>'LEGACY' AND termeni='CAPTURED' AND pret_bani_snapshot IS NOT NULL AND creat_la IS NOT NULL))
                )""");
            String codes = "'GYM_ACCESS','GROUP_CLASS_BOOKING','PERSONAL_TRAINER_REQUEST','PERSONALIZED_TRAINING_PROGRAM'";
            sql.execute("CREATE TABLE offer_entitlements (offer_id INTEGER NOT NULL REFERENCES tipuri_abonament(id), code VARCHAR(255) NOT NULL CHECK(code IN ("+codes+")), PRIMARY KEY(offer_id,code))");
            sql.execute("CREATE TABLE membership_entitlements (membership_id INTEGER NOT NULL REFERENCES abonamente_clienti(id), code VARCHAR(255) NOT NULL CHECK(code IN ("+codes+")), PRIMARY KEY(membership_id,code))");
        }
        for (var offer : offers.values()) {
            try (var insert = connection.prepareStatement("INSERT INTO tipuri_abonament(id,denumire,pret_bani,moneda,durata_zile,beneficii,este_activ,termeni_confirmati) VALUES (?,?,?,'RON',?,?,?,?)")) {
                insert.setLong(1, offer.id); insert.setString(2, offer.name); insert.setLong(3, offer.amount);
                insert.setInt(4, offer.days); insert.setString(5, offer.description);
                insert.setInt(6, offer.active && offer.amount > 0 ? 1 : 0);
                insert.setInt(7, !offer.codes.isEmpty() && offer.amount > 0 ? 1 : 0); insert.executeUpdate();
            }
            insertCodes(connection, "offer_entitlements", "offer_id", offer.id, offer.codes);
        }
        for (var membership : memberships) {
            var offer = offers.get(membership.offer);
            try (var insert = connection.prepareStatement("""
                INSERT INTO abonamente_clienti(id,client_id,tip_id,inceput_la,expira_la,incheiat_la,stare,sursa,termeni,
                  denumire_snapshot,beneficii_snapshot,moneda_snapshot,durata_zile_snapshot)
                VALUES (?,?,?,?,?, ?,?,'LEGACY','LEGACY_ESTIMATE',?,?,'RON',?)""")) {
                insert.setLong(1, membership.id); insert.setLong(2, membership.client); insert.setLong(3, membership.offer);
                insert.setLong(4, membership.start); insert.setLong(5, membership.end);
                if (membership.open) insert.setNull(6, java.sql.Types.INTEGER); else insert.setLong(6, membership.end);
                insert.setString(7, membership.open ? "OPEN" : "ENDED");
                insert.setString(8, offer.name); insert.setString(9, offer.description); insert.setInt(10, offer.days);
                insert.executeUpdate();
            }
            insertCodes(connection, "membership_entitlements", "membership_id", membership.id, offer.codes);
        }
        try (var sql = connection.createStatement()) {
            sql.execute("DROP TABLE legacy_memberships_v3");
            sql.execute("DROP TABLE legacy_offers_v3");
            restoreSequence(connection,"tipuri_abonament",offerSequence);
            restoreSequence(connection,"abonamente_clienti",membershipSequence);
            sql.execute("CREATE INDEX idx_membership_client_period ON abonamente_clienti(client_id,stare,inceput_la,expira_la)");
            sql.execute("CREATE INDEX idx_membership_offer ON abonamente_clienti(tip_id)");
            for (String operation : List.of("INSERT", "UPDATE")) {
                sql.execute("CREATE TRIGGER membership_overlap_"+operation.toLowerCase(Locale.ROOT)+" BEFORE "+operation+" ON abonamente_clienti "
                    + "WHEN NEW.stare='OPEN' AND EXISTS(SELECT 1 FROM abonamente_clienti m WHERE m.client_id=NEW.client_id AND m.stare='OPEN' "
                    + "AND m.id<>NEW.id AND NEW.inceput_la<m.expira_la AND m.inceput_la<NEW.expira_la) "
                    + "BEGIN SELECT RAISE(ABORT,'Conflicting membership period'); END");
            }
            sql.execute("""
                CREATE TRIGGER membership_terms_immutable BEFORE UPDATE ON abonamente_clienti
                WHEN NEW.client_id IS NOT OLD.client_id OR NEW.tip_id IS NOT OLD.tip_id
                  OR NEW.inceput_la IS NOT OLD.inceput_la OR NEW.expira_la IS NOT OLD.expira_la
                  OR NEW.creat_la IS NOT OLD.creat_la OR NEW.sursa IS NOT OLD.sursa OR NEW.termeni IS NOT OLD.termeni
                  OR NEW.denumire_snapshot IS NOT OLD.denumire_snapshot OR NEW.beneficii_snapshot IS NOT OLD.beneficii_snapshot
                  OR NEW.pret_bani_snapshot IS NOT OLD.pret_bani_snapshot OR NEW.moneda_snapshot IS NOT OLD.moneda_snapshot
                  OR NEW.durata_zile_snapshot IS NOT OLD.durata_zile_snapshot OR NEW.predecessor_id IS NOT OLD.predecessor_id
                BEGIN SELECT RAISE(ABORT,'Membership terms are immutable'); END""");
            sql.execute("""
                CREATE TRIGGER membership_terminal_immutable BEFORE UPDATE OF stare,incheiat_la ON abonamente_clienti
                WHEN OLD.stare<>'OPEN' AND (NEW.stare IS NOT OLD.stare OR NEW.incheiat_la IS NOT OLD.incheiat_la)
                BEGIN SELECT RAISE(ABORT,'Terminal membership transition'); END""");
            sql.execute("""
                CREATE TRIGGER membership_predecessor_owner BEFORE INSERT ON abonamente_clienti
                WHEN NEW.predecessor_id IS NOT NULL AND NOT EXISTS (
                  SELECT 1 FROM abonamente_clienti m WHERE m.id=NEW.predecessor_id AND m.client_id=NEW.client_id)
                BEGIN SELECT RAISE(ABORT,'Invalid membership predecessor'); END""");
        }
    }
    private static void insertCodes(Connection connection, String table, String key, long id, Set<String> codes) throws Exception {
        try (var insert = connection.prepareStatement("INSERT INTO "+table+"("+key+",code) VALUES (?,?)")) {
            for (String code : codes) { insert.setLong(1,id); insert.setString(2,code); insert.executeUpdate(); }
        }
    }
    private static long sequence(Connection connection,String table) throws Exception {
        try(var query=connection.prepareStatement("SELECT seq FROM sqlite_sequence WHERE name=?")) {
            query.setString(1,table);
            try(var rows=query.executeQuery()) { return rows.next() ? rows.getLong(1) : 0; }
        }
    }
    private static void restoreSequence(Connection connection,String table,long previous) throws Exception {
        try(var update=connection.prepareStatement("UPDATE sqlite_sequence SET seq=max(seq,?) WHERE name=?")) {
            update.setLong(1,previous); update.setString(2,table);
            if(update.executeUpdate()==0) {
                try(var insert=connection.prepareStatement("INSERT INTO sqlite_sequence(name,seq) VALUES(?,?)")) {
                    insert.setString(1,table); insert.setLong(2,previous); insert.executeUpdate();
                }
            }
        }
    }
}
