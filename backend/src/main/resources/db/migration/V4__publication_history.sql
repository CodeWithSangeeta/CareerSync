CREATE TABLE careersync.publication_event (
    event_id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    owner_id uuid NOT NULL,
    link_kind text NOT NULL,
    scope_id uuid NOT NULL,
    resume_id uuid NOT NULL,
    previous_version_id uuid,
    version_id uuid NOT NULL,
    action text NOT NULL CHECK (action IN ('publish','update','rollback')),
    changed_at timestamptz NOT NULL DEFAULT now(),
    public_note varchar(300),
    FOREIGN KEY (owner_id,link_kind,scope_id) REFERENCES careersync.resume_link,
    FOREIGN KEY (owner_id,resume_id,version_id) REFERENCES careersync.published_version,
    FOREIGN KEY (owner_id,resume_id,previous_version_id) REFERENCES careersync.published_version
);
CREATE INDEX publication_event_link ON careersync.publication_event (owner_id,link_kind,scope_id,event_id DESC);

INSERT INTO careersync.publication_event (owner_id,link_kind,scope_id,resume_id,version_id,action)
SELECT owner_id,link_kind,scope_id,resume_id,current_version_id,'publish' FROM careersync.resume_link;
