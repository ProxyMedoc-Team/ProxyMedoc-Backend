--liquibase formatted sql

--changeset proxymedoc:bloc6-audit-02
--comment: Séquence de chaîne nécessaire à la détection des suppressions et des trous.
ALTER TABLE journal_audit ADD COLUMN sequence_id BIGINT;

WITH RECURSIVE chaine AS (
    SELECT 1::BIGINT AS sequence_id, id, empreinte,
           ARRAY[id] AS chemin
      FROM journal_audit
     WHERE empreinte_precedente = repeat('0', 64)
    UNION ALL
    SELECT c.sequence_id + 1, j.id, j.empreinte, c.chemin || j.id
      FROM chaine c
      JOIN journal_audit j ON j.empreinte_precedente = c.empreinte
     WHERE NOT j.id = ANY(c.chemin)
)
UPDATE journal_audit j
   SET sequence_id = c.sequence_id
  FROM chaine c
 WHERE j.id = c.id;

ALTER TABLE journal_audit ALTER COLUMN sequence_id SET NOT NULL;
ALTER TABLE journal_audit ADD CONSTRAINT uq_journal_audit_sequence UNIQUE (sequence_id);

ALTER TABLE journal_audit_chaine
    ADD COLUMN derniere_sequence BIGINT NOT NULL DEFAULT 0;
UPDATE journal_audit_chaine
   SET derniere_sequence = COALESCE((SELECT MAX(sequence_id) FROM journal_audit), 0)
 WHERE singleton = TRUE;
