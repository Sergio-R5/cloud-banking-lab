-- Esquema propiedad exclusiva de transferencias-service (usuario transferencias_app).

CREATE TABLE transferencias (
    id                     UUID           PRIMARY KEY,
    idempotency_key        VARCHAR(100)   NOT NULL,
    hash_solicitud         VARCHAR(64)    NOT NULL,
    cuenta_origen          BIGINT         NOT NULL,
    cuenta_destino         BIGINT         NOT NULL,
    monto                  NUMERIC(15, 2) NOT NULL,
    estado                 VARCHAR(20)    NOT NULL,
    codigo_motivo          VARCHAR(50),
    motivo                 VARCHAR(400),
    correlation_id         VARCHAR(64),
    intentos_recuperacion  INT            NOT NULL DEFAULT 0,
    creada_en              TIMESTAMPTZ    NOT NULL DEFAULT now(),
    actualizada_en         TIMESTAMPTZ    NOT NULL DEFAULT now(),
    -- Idempotencia: una misma Idempotency-Key solo puede crear UNA transferencia
    CONSTRAINT uk_transferencias_idempotency UNIQUE (idempotency_key),
    CONSTRAINT ck_transferencias_monto CHECK (monto > 0),
    CONSTRAINT ck_transferencias_cuentas CHECK (cuenta_origen <> cuenta_destino),
    CONSTRAINT ck_transferencias_estado CHECK (estado IN
        ('PENDIENTE', 'DEBITADA', 'COMPLETADA', 'RECHAZADA', 'COMPENSADA', 'EN_REVISION'))
);

CREATE INDEX idx_transferencias_origen ON transferencias (cuenta_origen, creada_en DESC);
CREATE INDEX idx_transferencias_destino ON transferencias (cuenta_destino, creada_en DESC);
CREATE INDEX idx_transferencias_por_recuperar ON transferencias (actualizada_en)
    WHERE estado IN ('PENDIENTE', 'DEBITADA', 'EN_REVISION');

-- Historial de estados de la Saga (trazabilidad / auditoria)
CREATE TABLE transferencia_historial (
    id                BIGSERIAL    PRIMARY KEY,
    transferencia_id  UUID         NOT NULL REFERENCES transferencias (id),
    estado_anterior   VARCHAR(20),
    estado_nuevo      VARCHAR(20)  NOT NULL,
    detalle           VARCHAR(400),
    fecha             TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_historial_transferencia ON transferencia_historial (transferencia_id, id);

-- Transactional Outbox: el evento se guarda en la MISMA transaccion local que el cambio
-- de estado; un proceso aparte lo publica en SQS y marca publicado_en.
CREATE TABLE outbox (
    id            UUID         PRIMARY KEY,
    agregado_id   UUID         NOT NULL,
    tipo          VARCHAR(40)  NOT NULL,
    payload       TEXT         NOT NULL,
    creado_en     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    publicado_en  TIMESTAMPTZ,
    intentos      INT          NOT NULL DEFAULT 0,
    ultimo_error  VARCHAR(400)
);

CREATE INDEX idx_outbox_pendientes ON outbox (creado_en) WHERE publicado_en IS NULL;
