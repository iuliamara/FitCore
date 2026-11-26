package com.fitcore.database.migration;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;
import java.util.UUID;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import org.springframework.security.crypto.password.PasswordEncoder;

/** V1 stores plaintext by contract. Never guess its format from the value's prefix. */
public final class V2__secure_passwords extends BaseJavaMigration {
    private final PasswordEncoder encoder;

    public V2__secure_passwords(PasswordEncoder encoder) { this.encoder = encoder; }

    @Override
    public Integer getChecksum() { return 2026112601; }

    @Override
    public void migrate(Context context) throws Exception {
        Connection connection = context.getConnection();
        record Legacy(long id, String email, String password) {}
        var accounts = new ArrayList<Legacy>();
        var emails = new HashSet<String>();
        try (var statement = connection.createStatement();
             var rows = statement.executeQuery("SELECT id, email, parola FROM users ORDER BY id")) {
            while (rows.next()) {
                String email = rows.getString("email").strip().toLowerCase(Locale.ROOT);
                if (!emails.add(email)) {
                    throw new IllegalStateException("Normalized email collision; resolve supported database accounts offline before retrying V2");
                }
                accounts.add(new Legacy(rows.getLong("id"), email, rows.getString("parola")));
            }
        }
        try (var statement = connection.createStatement()) {
            statement.execute("ALTER TABLE users ADD COLUMN password_encoding VARCHAR(16) NOT NULL DEFAULT 'BCRYPT' CHECK(password_encoding = 'BCRYPT')");
            statement.execute("ALTER TABLE users ADD COLUMN password_reset_required BOOLEAN NOT NULL DEFAULT 0 CHECK(password_reset_required IN (0,1))");
        }
        try (var update = connection.prepareStatement("UPDATE users SET email=?, parola=?, password_reset_required=? WHERE id=?")) {
            for (Legacy account : accounts) {
                boolean reset = account.password().getBytes(StandardCharsets.UTF_8).length > 72;
                update.setString(1, account.email());
                // BCrypt cannot represent these V1 inputs safely. Preserve the account but lock login
                // until the explicit, local maintenance reset is performed. No plaintext fallback.
                update.setString(2, encoder.encode(reset ? UUID.randomUUID().toString() : account.password()));
                update.setInt(3, reset ? 1 : 0);
                update.setLong(4, account.id());
                update.executeUpdate();
            }
        }
        try (var statement = connection.createStatement()) {
            String invalid = "NEW.password_encoding <> 'BCRYPT' OR length(NEW.parola) <> 60 OR substr(NEW.parola,1,4) NOT IN ('$2a$','$2b$','$2y$')";
            statement.execute("CREATE TRIGGER users_encoded_insert BEFORE INSERT ON users WHEN " + invalid
                    + " BEGIN SELECT RAISE(ABORT, 'Encoded credential required'); END");
            statement.execute("CREATE TRIGGER users_encoded_update BEFORE UPDATE OF parola, password_encoding ON users WHEN " + invalid
                    + " BEGIN SELECT RAISE(ABORT, 'Encoded credential required'); END");
        }
    }
}
