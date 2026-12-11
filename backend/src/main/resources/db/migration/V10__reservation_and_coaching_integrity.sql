-- Leave existing rows intact. Either index fails the migration if legacy rows conflict.
CREATE UNIQUE INDEX uq_reservations_client_class ON rezervari(client_id, clasa_id);
CREATE UNIQUE INDEX uq_coaching_one_accepted_per_client ON colaborari(client_id) WHERE status = 'accepted';
