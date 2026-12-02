-- Pin historical credit conditions on compra/corte and add catalog item ELE-003.

-- 1. Add nullable id_condicion foreign keys and supporting indexes on compra and corte.
ALTER TABLE compra
    ADD COLUMN IF NOT EXISTS id_condicion UUID NULL REFERENCES condicion_crediticia(id_condicion);

ALTER TABLE corte
    ADD COLUMN IF NOT EXISTS id_condicion UUID NULL REFERENCES condicion_crediticia(id_condicion);

CREATE INDEX IF NOT EXISTS idx_compra_condicion ON compra (id_condicion);
CREATE INDEX IF NOT EXISTS idx_corte_condicion ON corte (id_condicion);

-- 2. Backfill compra.id_condicion with the condition active at compra.fecha_hora (or earliest for the client).
UPDATE compra c
SET id_condicion = COALESCE(
    (
        SELECT cc.id_condicion
        FROM condicion_crediticia cc
        WHERE cc.id_cliente = c.id_cliente
          AND cc.vigente_desde <= c.fecha_hora
          AND (cc.vigente_hasta IS NULL OR cc.vigente_hasta > c.fecha_hora)
        ORDER BY cc.vigente_desde DESC
        LIMIT 1
    ),
    (
        SELECT cc.id_condicion
        FROM condicion_crediticia cc
        WHERE cc.id_cliente = c.id_cliente
        ORDER BY cc.vigente_desde ASC
        LIMIT 1
    )
)
WHERE c.id_condicion IS NULL;

-- 3. Backfill corte.id_condicion with the condition active at corte.fecha_hora_corte (or earliest for the client).
UPDATE corte c
SET id_condicion = COALESCE(
    (
        SELECT cc.id_condicion
        FROM condicion_crediticia cc
        WHERE cc.id_cliente = c.id_cliente
          AND cc.vigente_desde <= c.fecha_hora_corte
          AND (cc.vigente_hasta IS NULL OR cc.vigente_hasta > c.fecha_hora_corte)
        ORDER BY cc.vigente_desde DESC
        LIMIT 1
    ),
    (
        SELECT cc.id_condicion
        FROM condicion_crediticia cc
        WHERE cc.id_cliente = c.id_cliente
        ORDER BY cc.vigente_desde ASC
        LIMIT 1
    )
)
WHERE c.id_condicion IS NULL;

-- 4. Insert catalog product ELE-003 idempotently, only where the demo store exists.
INSERT INTO producto_servicio (
    id_producto, id_tienda, codigo, descripcion, categoria,
    unidad_medida, imagen_url, precio_contado, precio_credito,
    permite_pago_unico, permite_cuotas, estado
)
SELECT '55555555-5555-4555-8555-000000000304', t.id_tienda, 'ELE-003', 'Frigobar 93 L puerta reversible',
       'Otros', 'Unidad', '/assets/products/default-product.jpg', 510.00, 540.00, TRUE, TRUE, 'ACTIVO'
FROM tienda t
WHERE t.id_tienda = '11111111-1111-4111-8111-000000000001'
ON CONFLICT DO NOTHING;
