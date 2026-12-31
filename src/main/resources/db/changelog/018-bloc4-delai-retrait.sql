--liquibase formatted sql

--changeset proxymedoc:bloc4-delai-retrait
ALTER TABLE reservation ADD COLUMN IF NOT EXISTS expire_le TIMESTAMP;
