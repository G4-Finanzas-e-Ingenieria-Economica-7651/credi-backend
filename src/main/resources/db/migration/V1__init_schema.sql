CREATE TABLE rol (
    id_rol SMALLSERIAL PRIMARY KEY,
    nombre VARCHAR(40) NOT NULL UNIQUE,
    descripcion VARCHAR(200)
);

CREATE TABLE tienda (
    id_tienda UUID PRIMARY KEY,
    ruc VARCHAR(11) NOT NULL UNIQUE CHECK (ruc ~ '^[0-9]{11}$'),
    razon_social VARCHAR(150) NOT NULL,
    nombre_comercial VARCHAR(120) NOT NULL,
    giro VARCHAR(80) NOT NULL,
    direccion VARCHAR(200) NOT NULL,
    telefono VARCHAR(20) NOT NULL,
    estado VARCHAR(15) NOT NULL CHECK (estado IN ('ACTIVA', 'INACTIVA')),
    fecha_baja DATE NULL,
    created_at TIMESTAMP NOT NULL
);

CREATE TABLE usuario (
    id_usuario UUID PRIMARY KEY,
    id_rol SMALLINT NOT NULL REFERENCES rol(id_rol),
    id_tienda UUID NULL REFERENCES tienda(id_tienda),
    correo VARCHAR(254) NOT NULL UNIQUE,
    nombre_completo VARCHAR(150) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    estado VARCHAR(15) NOT NULL CHECK (estado IN ('ACTIVO', 'BLOQUEADO', 'INACTIVO')),
    created_at TIMESTAMP NOT NULL
);

CREATE TABLE cliente (
    id_cliente UUID PRIMARY KEY,
    id_tienda UUID NOT NULL REFERENCES tienda(id_tienda),
    id_usuario UUID NULL UNIQUE REFERENCES usuario(id_usuario),
    codigo_cliente VARCHAR(20) NOT NULL,
    tipo_documento VARCHAR(10) NOT NULL CHECK (tipo_documento IN ('DNI', 'CE', 'OTRO')),
    numero_documento VARCHAR(20) NOT NULL,
    nombres VARCHAR(100) NOT NULL,
    apellidos VARCHAR(120) NOT NULL,
    telefono VARCHAR(20) NOT NULL,
    direccion VARCHAR(250) NULL,
    estado VARCHAR(15) NOT NULL CHECK (estado IN ('ACTIVO', 'BLOQUEADO', 'INACTIVO')),
    created_at TIMESTAMP NOT NULL,
    UNIQUE (id_tienda, tipo_documento, numero_documento),
    UNIQUE (id_tienda, codigo_cliente)
);

CREATE TABLE condicion_crediticia (
    id_condicion UUID PRIMARY KEY,
    id_cliente UUID NOT NULL REFERENCES cliente(id_cliente),
    moneda CHAR(3) NOT NULL CHECK (moneda IN ('PEN', 'USD')),
    limite_credito NUMERIC(14,2) NOT NULL CHECK (limite_credito >= 0),
    plazo_max_meses SMALLINT NOT NULL CHECK (plazo_max_meses > 0),
    dia_corte SMALLINT NOT NULL CHECK (dia_corte BETWEEN 1 AND 28),
    hora_corte TIME NOT NULL,
    dia_pago SMALLINT NOT NULL CHECK (dia_pago BETWEEN 1 AND 28),
    tipo_tasa_comp VARCHAR(10) NOT NULL CHECK (tipo_tasa_comp IN ('NOMINAL', 'EFECTIVA')),
    periodo_tasa_comp VARCHAR(10) NOT NULL CHECK (periodo_tasa_comp IN ('ANUAL', 'SEMESTRAL', 'TRIMESTRAL', 'MENSUAL', 'QUINCENAL', 'DIARIA')),
    tasa_comp NUMERIC(18,10) NOT NULL CHECK (tasa_comp >= 0),
    capitalizacion_dias_comp SMALLINT NULL CHECK (capitalizacion_dias_comp > 0),
    tipo_tasa_mora VARCHAR(10) NOT NULL CHECK (tipo_tasa_mora IN ('NOMINAL', 'EFECTIVA')),
    periodo_tasa_mora VARCHAR(10) NOT NULL CHECK (periodo_tasa_mora IN ('ANUAL', 'SEMESTRAL', 'TRIMESTRAL', 'MENSUAL', 'QUINCENAL', 'DIARIA')),
    tasa_mora NUMERIC(18,10) NOT NULL CHECK (tasa_mora >= 0),
    capitalizacion_dias_mora SMALLINT NULL CHECK (capitalizacion_dias_mora > 0),
    acepta_ley_27291 BOOLEAN NOT NULL DEFAULT TRUE,
    vigente_desde TIMESTAMP NOT NULL,
    vigente_hasta TIMESTAMP NULL
);

CREATE UNIQUE INDEX uq_condicion_vigente
    ON condicion_crediticia (id_cliente)
    WHERE vigente_hasta IS NULL;

CREATE TABLE producto_servicio (
    id_producto UUID PRIMARY KEY,
    id_tienda UUID NOT NULL REFERENCES tienda(id_tienda),
    codigo VARCHAR(30) NOT NULL,
    descripcion VARCHAR(200) NOT NULL,
    marca VARCHAR(100) NULL,
    proveedor VARCHAR(150) NULL,
    categoria VARCHAR(60) NOT NULL DEFAULT 'Abarrotes',
    unidad_medida VARCHAR(30) NOT NULL,
    imagen_url TEXT NULL,
    precio_contado NUMERIC(14,2) NOT NULL CHECK (precio_contado > 0),
    precio_credito NUMERIC(14,2) NOT NULL CHECK (precio_credito >= precio_contado),
    permite_pago_unico BOOLEAN NOT NULL,
    permite_cuotas BOOLEAN NOT NULL,
    estado VARCHAR(15) NOT NULL CHECK (estado IN ('ACTIVO', 'BAJA')),
    UNIQUE (id_tienda, codigo)
);

CREATE TABLE compra (
    id_compra UUID PRIMARY KEY,
    id_cliente UUID NOT NULL REFERENCES cliente(id_cliente),
    id_usuario_registro UUID NOT NULL REFERENCES usuario(id_usuario),
    codigo_ticket VARCHAR(20) NOT NULL,
    descripcion_resumen VARCHAR(250) NOT NULL,
    fecha_hora TIMESTAMP NOT NULL,
    moneda CHAR(3) NOT NULL CHECK (moneda IN ('PEN', 'USD')),
    modalidad VARCHAR(12) NOT NULL CHECK (modalidad IN ('PAGO_UNICO', 'CUOTAS')),
    numero_cuotas SMALLINT NOT NULL CHECK (numero_cuotas > 0),
    total_credito NUMERIC(14,2) NOT NULL CHECK (total_credito > 0),
    estado VARCHAR(15) NOT NULL CHECK (estado IN ('REGISTRADA', 'ANULADA', 'CANCELADA'))
);

CREATE TABLE detalle_compra (
    id_detalle UUID PRIMARY KEY,
    id_compra UUID NOT NULL REFERENCES compra(id_compra),
    numero_linea SMALLINT NOT NULL CHECK (numero_linea > 0),
    id_producto UUID NOT NULL REFERENCES producto_servicio(id_producto),
    cantidad NUMERIC(12,3) NOT NULL CHECK (cantidad > 0),
    precio_unitario_credito NUMERIC(14,2) NOT NULL CHECK (precio_unitario_credito > 0),
    subtotal NUMERIC(14,2) NOT NULL CHECK (subtotal > 0),
    UNIQUE (id_compra, numero_linea)
);

CREATE TABLE financiamiento (
    id_financiamiento UUID PRIMARY KEY,
    id_compra UUID NOT NULL UNIQUE REFERENCES compra(id_compra),
    capital_inicial NUMERIC(14,2) NOT NULL,
    dias_gracia SMALLINT NOT NULL CHECK (dias_gracia >= 0),
    capital_capitalizado NUMERIC(14,2) NOT NULL,
    tasa_mensual NUMERIC(18,10) NOT NULL,
    fecha_primer_pago DATE NOT NULL,
    numero_cuotas SMALLINT NOT NULL CHECK (numero_cuotas > 0),
    cuota_constante NUMERIC(14,2) NOT NULL
);

CREATE TABLE cuota (
    id_cuota UUID PRIMARY KEY,
    id_financiamiento UUID NOT NULL REFERENCES financiamiento(id_financiamiento),
    numero_cuota SMALLINT NOT NULL CHECK (numero_cuota > 0),
    fecha_vencimiento DATE NOT NULL,
    capital NUMERIC(14,2) NOT NULL CHECK (capital >= 0),
    interes NUMERIC(14,2) NOT NULL CHECK (interes >= 0),
    importe NUMERIC(14,2) NOT NULL CHECK (importe > 0),
    saldo_insoluto NUMERIC(14,2) NOT NULL CHECK (saldo_insoluto >= 0),
    estado VARCHAR(15) NOT NULL CHECK (estado IN ('PENDIENTE', 'EXIGIBLE', 'PAGADA')),
    UNIQUE (id_financiamiento, numero_cuota)
);

CREATE TABLE corte (
    id_corte UUID PRIMARY KEY,
    id_cliente UUID NOT NULL REFERENCES cliente(id_cliente),
    fecha_hora_corte TIMESTAMP NOT NULL,
    fecha_pago DATE NOT NULL,
    capital_exigible NUMERIC(14,2) NOT NULL,
    interes_compensatorio NUMERIC(14,2) NOT NULL,
    total_corte NUMERIC(14,2) NOT NULL,
    estado VARCHAR(15) NOT NULL CHECK (estado IN ('GENERADO', 'VENCIDO', 'PAGADO')),
    UNIQUE (id_cliente, fecha_hora_corte)
);

CREATE TABLE item_corte (
    id_item_corte UUID PRIMARY KEY,
    id_corte UUID NOT NULL REFERENCES corte(id_corte),
    id_compra UUID NULL REFERENCES compra(id_compra),
    id_cuota UUID NULL REFERENCES cuota(id_cuota),
    tipo_item VARCHAR(15) NOT NULL CHECK (tipo_item IN ('COMPRA', 'CUOTA')),
    capital NUMERIC(14,2) NOT NULL,
    interes NUMERIC(14,2) NOT NULL,
    total NUMERIC(14,2) NOT NULL
);

CREATE UNIQUE INDEX uq_item_corte_compra
    ON item_corte (id_corte, id_compra)
    WHERE id_compra IS NOT NULL;

CREATE UNIQUE INDEX uq_item_corte_cuota
    ON item_corte (id_corte, id_cuota)
    WHERE id_cuota IS NOT NULL;

CREATE TABLE pago (
    id_pago UUID PRIMARY KEY,
    id_corte UUID NOT NULL UNIQUE REFERENCES corte(id_corte),
    id_usuario_registro UUID NOT NULL REFERENCES usuario(id_usuario),
    fecha_hora TIMESTAMP NOT NULL,
    monto_total NUMERIC(14,2) NOT NULL CHECK (monto_total > 0),
    interes_moratorio NUMERIC(14,2) NOT NULL CHECK (interes_moratorio >= 0),
    interes_compensatorio NUMERIC(14,2) NOT NULL CHECK (interes_compensatorio >= 0),
    capital NUMERIC(14,2) NOT NULL CHECK (capital >= 0),
    medio_pago VARCHAR(20) NOT NULL CHECK (medio_pago IN ('EFECTIVO', 'YAPE_PLIN', 'POS')),
    nro_operacion VARCHAR(30) NULL
);

CREATE TABLE parametro_tasa (
    id_parametro UUID PRIMARY KEY,
    moneda CHAR(3) NOT NULL CHECK (moneda IN ('PEN', 'USD')),
    tipo_tasa VARCHAR(20) NOT NULL CHECK (tipo_tasa IN ('COMPENSATORIA', 'MORATORIA')),
    valor_maximo NUMERIC(18,10) NOT NULL CHECK (valor_maximo >= 0),
    vigente_desde DATE NOT NULL,
    vigente_hasta DATE NULL,
    fuente TEXT NOT NULL,
    UNIQUE (moneda, tipo_tasa, vigente_desde)
);

CREATE TABLE auditoria (
    id_auditoria UUID PRIMARY KEY,
    id_usuario UUID NULL REFERENCES usuario(id_usuario),
    id_tienda UUID NULL REFERENCES tienda(id_tienda),
    fecha_hora TIMESTAMP NOT NULL,
    accion VARCHAR(60) NOT NULL,
    entidad VARCHAR(60) NOT NULL,
    id_registro UUID NULL,
    detalle_json JSONB NULL
);

CREATE INDEX idx_usuario_tienda ON usuario (id_tienda);
CREATE INDEX idx_cliente_tienda ON cliente (id_tienda);
CREATE INDEX idx_producto_tienda ON producto_servicio (id_tienda);
CREATE INDEX idx_compra_cliente_fecha ON compra (id_cliente, fecha_hora DESC);
CREATE INDEX idx_corte_cliente_estado ON corte (id_cliente, estado);
CREATE INDEX idx_auditoria_tienda_fecha ON auditoria (id_tienda, fecha_hora DESC);
