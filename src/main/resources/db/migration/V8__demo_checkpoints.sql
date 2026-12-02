-- Restore points used by the presenter console (demo mode). Managed with JDBC only; no JPA entity.
CREATE TABLE IF NOT EXISTS demo_punto_control (
    nombre VARCHAR(60) PRIMARY KEY,
    paso INTEGER NULL,
    creado_en TIMESTAMPTZ NOT NULL DEFAULT now(),
    datos JSONB NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_demo_punto_control_paso ON demo_punto_control (paso);
