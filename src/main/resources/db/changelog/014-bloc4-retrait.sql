--liquibase formatted sql

--changeset proxymedoc:bloc4-retrait
ALTER TABLE reservation ADD COLUMN IF NOT EXISTS code_retrait VARCHAR(12);
ALTER TABLE reservation ADD COLUMN IF NOT EXISTS date_retrait DATE;
