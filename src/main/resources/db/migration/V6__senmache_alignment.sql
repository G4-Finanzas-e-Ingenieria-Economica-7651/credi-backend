-- Align payment targets, overdue compensatory tracking, high-ticket products, and CLI-004 seed data.

ALTER TABLE pago
    ALTER COLUMN id_corte DROP NOT NULL;

ALTER TABLE pago
    ADD COLUMN IF NOT EXISTS id_compra UUID NULL REFERENCES compra(id_compra),
    ADD COLUMN IF NOT EXISTS interes_comp_adicional NUMERIC(14,2) NOT NULL DEFAULT 0.00;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint c
        JOIN pg_class t ON c.conrelid = t.oid
        JOIN pg_namespace n ON n.oid = t.relnamespace
        WHERE n.nspname = current_schema()
          AND t.relname = 'pago'
          AND c.conname = 'chk_pago_target'
    ) THEN
        ALTER TABLE pago
            ADD CONSTRAINT chk_pago_target CHECK (id_corte IS NOT NULL OR id_compra IS NOT NULL);
    END IF;
END $$;

CREATE UNIQUE INDEX IF NOT EXISTS uq_pago_compra
    ON pago (id_compra)
    WHERE id_compra IS NOT NULL;

INSERT INTO producto_servicio (
    id_producto, id_tienda, codigo, descripcion, categoria,
    unidad_medida, imagen_url, precio_contado, precio_credito,
    permite_pago_unico, permite_cuotas, estado
) VALUES
('55555555-5555-4555-8555-000000000301', '11111111-1111-4111-8111-000000000001', 'CAN-001', 'Canasta Familiar Premium', 'Abarrotes', 'Caja', '/assets/products/canasta-familiar.jpg', 170.00, 180.00, TRUE, TRUE, 'ACTIVO'),
('55555555-5555-4555-8555-000000000302', '11111111-1111-4111-8111-000000000001', 'ELE-001', 'Licuadora Oster 600W', 'Otros', 'Unidad', '/assets/products/default-product.jpg', 225.00, 240.00, TRUE, TRUE, 'ACTIVO'),
('55555555-5555-4555-8555-000000000303', '11111111-1111-4111-8111-000000000001', 'ELE-002', 'Cocina de Mesa 4 Hornillas', 'Otros', 'Unidad', '/assets/products/default-product.jpg', 395.00, 420.00, TRUE, TRUE, 'ACTIVO')
ON CONFLICT DO NOTHING;

INSERT INTO usuario (id_usuario, id_rol, id_tienda, correo, nombre_completo, password_hash, estado, created_at) VALUES
('22222222-2222-4222-8222-000000000010', (SELECT id_rol FROM rol WHERE nombre = 'CLIENTE'), '11111111-1111-4111-8111-000000000001', 'elena.vargas', 'Elena Sofia Vargas Paredes', '$2a$10$g./MtFTsvBsKDPLJ7RuyYeUQrFi1N.yilAIZBDlq/rr.F7CZbFq66', 'ACTIVO', '2026-11-01 09:00:00')
ON CONFLICT DO NOTHING;

INSERT INTO cliente (
    id_cliente, id_tienda, id_usuario, codigo_cliente, tipo_documento, numero_documento,
    nombres, apellidos, telefono, direccion, estado, created_at
) VALUES
('33333333-3333-4333-8333-000000000004', '11111111-1111-4111-8111-000000000001', '22222222-2222-4222-8222-000000000010', 'CLI-004', 'DNI', '46829105', 'Elena Sofia', 'Vargas Paredes', '+51 987 654 324', 'Av. Los Jardines 310, SJL', 'ACTIVO', '2026-11-01 09:00:00')
ON CONFLICT DO NOTHING;

INSERT INTO condicion_crediticia (
    id_condicion, id_cliente, moneda, limite_credito, plazo_max_meses, dia_corte, hora_corte, dia_pago,
    tipo_tasa_comp, periodo_tasa_comp, tasa_comp, capitalizacion_dias_comp,
    tipo_tasa_mora, periodo_tasa_mora, tasa_mora, capitalizacion_dias_mora,
    acepta_ley_27291, vigente_desde, vigente_hasta
) VALUES
('44444444-4444-4444-8444-000000000004', '33333333-3333-4333-8333-000000000004', 'PEN', 1000.00, 6, 25, '23:59:00', 5, 'NOMINAL', 'ANUAL', 0.2400000000, 1, 'NOMINAL', 'ANUAL', 0.1200000000, 1, TRUE, '2026-11-01 09:00:00', NULL)
ON CONFLICT DO NOTHING;

INSERT INTO compra (
    id_compra, id_cliente, id_usuario_registro, codigo_ticket, descripcion_resumen,
    fecha_hora, moneda, modalidad, numero_cuotas, total_credito, estado
) VALUES
('66666666-6666-4666-8666-000000000006', '33333333-3333-4333-8333-000000000004', '22222222-2222-4222-8222-000000000002', 'REC-9105', 'Licuadora Oster 600W', '2026-11-01 10:30:00', 'PEN', 'PAGO_UNICO', 1, 240.00, 'REGISTRADA')
ON CONFLICT DO NOTHING;

INSERT INTO detalle_compra (
    id_detalle, id_compra, numero_linea, id_producto, cantidad, precio_unitario_credito, subtotal
) VALUES
('77777777-7777-4777-8777-000000000011', '66666666-6666-4666-8666-000000000006', 1, '55555555-5555-4555-8555-000000000302', 1.000, 240.00, 240.00)
ON CONFLICT DO NOTHING;

DO $$
DECLARE
    v_next_val BIGINT;
BEGIN
    SELECT GREATEST(
        9106,
        COALESCE(MAX(CAST(substring(codigo_ticket FROM '^REC-([0-9]+)$') AS BIGINT)), 0) + 1
    )
    INTO v_next_val
    FROM compra;

    PERFORM setval('compra_ticket_seq', v_next_val, false);
END $$;
