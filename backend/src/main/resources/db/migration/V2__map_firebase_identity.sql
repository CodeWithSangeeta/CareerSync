ALTER TABLE careersync.account_identity
    ADD COLUMN firebase_uid varchar(128),
    ADD CONSTRAINT account_identity_firebase_uid_key UNIQUE (firebase_uid);
