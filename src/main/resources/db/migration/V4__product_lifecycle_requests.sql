-- Add public store affiliation requests and trackable account lifecycle requests (recovery and closure).

CREATE TABLE solicitud_afiliacion_tienda (
    id_solicitud UUID PRIMARY KEY,
    codigo_seguimiento VARCHAR(30) NOT NULL UNIQUE,
    ruc VARCHAR(11) NOT NULL,
    razon_social VARCHAR(180) NOT NULL,
    nombre_comercial VARCHAR(120) NOT NULL,
    rubro VARCHAR(80) NOT NULL,
    direccion VARCHAR(200) NOT NULL,
    telefono VARCHAR(30) NOT NULL,
    nombre_titular VARCHAR(150) NOT NULL,
    dni_titular VARCHAR(15) NOT NULL,
    correo_titular VARCHAR(150) NOT NULL,
    codigo_verificacion VARCHAR(12) NOT NULL,
    verificado BOOLEAN NOT NULL DEFAULT FALSE,
    estado VARCHAR(30) NOT NULL CHECK (
        estado IN ('PENDIENTE_VERIFICACION', 'PENDIENTE_REVISION', 'APROBADA', 'RECHAZADA')
    ),
    motivo_resolucion TEXT NULL,
    id_tienda_creada UUID NULL REFERENCES tienda(id_tienda),
    created_at TIMESTAMP NOT NULL,
    resolved_at TIMESTAMP NULL
);

CREATE TABLE solicitud_cuenta (
    id_solicitud_cuenta UUID PRIMARY KEY,
    codigo_seguimiento VARCHAR(30) NOT NULL UNIQUE,
    tipo VARCHAR(30) NOT NULL CHECK (tipo IN ('RECUPERACION_CLAVE', 'BAJA_CUENTA')),
    identificador VARCHAR(150) NOT NULL,
    id_usuario UUID NULL REFERENCES usuario(id_usuario),
    id_tienda UUID NULL REFERENCES tienda(id_tienda),
    motivo TEXT NULL,
    deuda_pendiente NUMERIC(14,2) NOT NULL DEFAULT 0.00,
    estado VARCHAR(25) NOT NULL CHECK (estado IN ('PENDIENTE', 'ATENDIDA', 'RECHAZADA')),
    canal_contacto VARCHAR(200) NOT NULL,
    plazo_horas INT NOT NULL DEFAULT 24,
    nota_resolucion TEXT NULL,
    created_at TIMESTAMP NOT NULL,
    resolved_at TIMESTAMP NULL
);

CREATE INDEX idx_solicitud_afiliacion_ruc ON solicitud_afiliacion_tienda (ruc);
CREATE INDEX idx_solicitud_afiliacion_estado ON solicitud_afiliacion_tienda (estado);
CREATE INDEX idx_solicitud_cuenta_estado ON solicitud_cuenta (estado);
CREATE INDEX idx_solicitud_cuenta_tipo ON solicitud_cuenta (tipo);
CREATE INDEX idx_solicitud_cuenta_usuario ON solicitud_cuenta (id_usuario);
