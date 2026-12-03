-- Add AGOTADO product status to producto_servicio constraint and mark BEB-003 as AGOTADO.

ALTER TABLE producto_servicio
    DROP CONSTRAINT IF EXISTS producto_servicio_estado_check;

ALTER TABLE producto_servicio
    ADD CONSTRAINT producto_servicio_estado_check
    CHECK (estado IN ('ACTIVO', 'AGOTADO', 'BAJA'));

UPDATE producto_servicio
SET estado = 'AGOTADO'
WHERE id_producto = '55555555-5555-4555-8555-000000000020'
  AND codigo = 'BEB-003';
