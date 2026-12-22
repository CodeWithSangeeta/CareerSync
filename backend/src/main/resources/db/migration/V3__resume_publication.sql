CREATE TABLE careersync.published_version (
    owner_id uuid NOT NULL REFERENCES careersync.account_identity(id),
    resume_id uuid NOT NULL,
    version_id uuid NOT NULL,
    object_key text NOT NULL UNIQUE,
    sha256 char(64) NOT NULL,
    byte_count integer NOT NULL CHECK (byte_count BETWEEN 1 AND 25000000),
    ready boolean NOT NULL DEFAULT false,
    PRIMARY KEY (owner_id, resume_id, version_id)
);

CREATE TABLE careersync.resume_link (
    owner_id uuid NOT NULL,
    link_kind text NOT NULL CHECK (link_kind IN ('general', 'application')),
    scope_id uuid NOT NULL,
    resume_id uuid NOT NULL,
    original_version_id uuid NOT NULL,
    current_version_id uuid NOT NULL,
    capability varchar(43) NOT NULL UNIQUE,
    revoked boolean NOT NULL DEFAULT false,
    PRIMARY KEY (owner_id, link_kind, scope_id),
    FOREIGN KEY (owner_id, resume_id, original_version_id)
        REFERENCES careersync.published_version(owner_id, resume_id, version_id),
    FOREIGN KEY (owner_id, resume_id, current_version_id)
        REFERENCES careersync.published_version(owner_id, resume_id, version_id),
    CHECK (link_kind <> 'general' OR scope_id = resume_id)
);
