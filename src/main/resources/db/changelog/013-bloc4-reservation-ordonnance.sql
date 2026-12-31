--liquibase formatted sql

--changeset proxymedoc:bloc4-reservation-ordonnance
ALTER TABLE reservation ADD COLUMN IF NOT EXISTS prescription_id UUID REFERENCES prescription (id);
