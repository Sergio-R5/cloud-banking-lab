-- Esquema propiedad exclusiva de cuentas-service (usuario cuentas_app).
-- Ningun otro servicio tiene permisos sobre este esquema.

CREATE TABLE cuentas (
    id          BIGSERIAL      PRIMARY KEY,
    titular     VARCHAR(80)    NOT NULL,
    saldo       NUMERIC(15, 2) NOT NULL,
    estado      VARCHAR(20)    NOT NULL DEFAULT 'ACTIVA',
    creada_en   TIMESTAMPTZ    NOT NULL DEFAULT now(),
    CONSTRAINT ck_cuentas_saldo_no_negativo CHECK (saldo >= 0),
    CONSTRAINT ck_cuentas_estado CHECK (estado IN ('ACTIVA', 'BLOQUEADA'))
);

-- Cada movimiento pertenece a una transferencia. La restriccion UNIQUE
-- (transferencia_id, tipo) garantiza que una misma transferencia no pueda
-- debitar, acreditar ni revertir dos veces (idempotencia a nivel de base de datos).
CREATE TABLE movimientos (
    id                BIGSERIAL      PRIMARY KEY,
    cuenta_id         BIGINT         NOT NULL REFERENCES cuentas (id),
    transferencia_id  UUID           NOT NULL,
    tipo              VARCHAR(10)    NOT NULL,
    monto             NUMERIC(15, 2) NOT NULL,
    saldo_resultante  NUMERIC(15, 2) NOT NULL,
    creado_en         TIMESTAMPTZ    NOT NULL DEFAULT now(),
    CONSTRAINT ck_mov_tipo CHECK (tipo IN ('DEBITO', 'CREDITO', 'REVERSO')),
    CONSTRAINT ck_mov_monto_positivo CHECK (monto > 0),
    CONSTRAINT uk_mov_transferencia_tipo UNIQUE (transferencia_id, tipo)
);

CREATE INDEX idx_movimientos_cuenta ON movimientos (cuenta_id, creado_en DESC);

-- Eventos recibidos desde SQS. event_id UNIQUE descarta duplicados
-- (SQS entrega "al menos una vez").
CREATE TABLE notificaciones (
    id                BIGSERIAL    PRIMARY KEY,
    event_id          UUID         NOT NULL,
    transferencia_id  UUID         NOT NULL,
    tipo_evento       VARCHAR(40)  NOT NULL,
    detalle           TEXT         NOT NULL,
    recibida_en       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uk_notificaciones_event UNIQUE (event_id)
);
