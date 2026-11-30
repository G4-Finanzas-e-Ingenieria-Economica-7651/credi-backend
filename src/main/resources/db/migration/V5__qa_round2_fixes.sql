-- QA round 2 schema updates, sequences, backfill, constraints, indexes, and seed timestamp fixes.

ALTER TABLE corte
    ADD COLUMN IF NOT EXISTS secuencia SMALLINT NOT NULL DEFAULT 1;

DO $$
DECLARE
    v_con RECORD;
BEGIN
    FOR v_con IN
        SELECT c.conname
        FROM pg_constraint c
        JOIN pg_class t ON c.conrelid = t.oid
        JOIN pg_namespace n ON n.oid = t.relnamespace
        WHERE n.nspname = current_schema()
          AND t.relname = 'corte'
          AND c.contype = 'u'
          AND (
              SELECT array_agg(a.attname::text ORDER BY a.attname::text)
              FROM pg_attribute a
              WHERE a.attrelid = t.oid
                AND a.attnum = ANY(c.conkey)
          ) = ARRAY['fecha_hora_corte', 'id_cliente']
    LOOP
        EXECUTE format('ALTER TABLE corte DROP CONSTRAINT %I', v_con.conname);
    END LOOP;
END $$;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint c
        JOIN pg_class t ON c.conrelid = t.oid
        JOIN pg_namespace n ON n.oid = t.relnamespace
        WHERE n.nspname = current_schema()
          AND t.relname = 'corte'
          AND c.conname = 'uq_corte_cliente_fecha_secuencia'
    ) THEN
        ALTER TABLE corte
            ADD CONSTRAINT uq_corte_cliente_fecha_secuencia
            UNIQUE (id_cliente, fecha_hora_corte, secuencia);
    END IF;
END $$;

CREATE UNIQUE INDEX IF NOT EXISTS uq_corte_open_cycle
    ON corte (id_cliente, fecha_hora_corte)
    WHERE estado IN ('GENERADO', 'VENCIDO');

CREATE SEQUENCE IF NOT EXISTS compra_ticket_seq START WITH 9001 INCREMENT BY 1;

DO $$
DECLARE
    v_next_val BIGINT;
BEGIN
    SELECT GREATEST(
        9001,
        COALESCE(MAX(CAST(substring(codigo_ticket FROM '^REC-([0-9]+)$') AS BIGINT)), 0) + 1
    )
    INTO v_next_val
    FROM compra;

    PERFORM setval('compra_ticket_seq', v_next_val, false);
END $$;

ALTER TABLE pago
    ADD COLUMN IF NOT EXISTS codigo_comprobante VARCHAR(20);

CREATE SEQUENCE IF NOT EXISTS pago_folio_seq START WITH 1 INCREMENT BY 1;

DO $$
DECLARE
    v_row RECORD;
    v_seq BIGINT := 1;
    v_code VARCHAR(20);
BEGIN
    UPDATE pago
    SET codigo_comprobante = 'PAG-0001'
    WHERE id_pago = 'cccccccc-cccc-4ccc-8ccc-000000000001'
      AND codigo_comprobante IS NULL;

    IF EXISTS (SELECT 1 FROM pago WHERE codigo_comprobante = 'PAG-0001') THEN
        v_seq := 2;
    END IF;

    FOR v_row IN
        SELECT id_pago
        FROM pago
        WHERE codigo_comprobante IS NULL
        ORDER BY fecha_hora ASC, id_pago ASC
    LOOP
        LOOP
            v_code := CASE
                WHEN v_seq < 10000 THEN 'PAG-' || lpad(v_seq::text, 4, '0')
                ELSE 'PAG-' || v_seq::text
            END;
            EXIT WHEN NOT EXISTS (SELECT 1 FROM pago WHERE codigo_comprobante = v_code);
            v_seq := v_seq + 1;
        END LOOP;

        UPDATE pago
        SET codigo_comprobante = v_code
        WHERE id_pago = v_row.id_pago;

        v_seq := v_seq + 1;
    END LOOP;

    SELECT GREATEST(
        1,
        COALESCE(MAX(CAST(substring(codigo_comprobante FROM '^PAG-([0-9]+)$') AS BIGINT)), 0) + 1
    )
    INTO v_seq
    FROM pago;

    PERFORM setval('pago_folio_seq', v_seq, false);
END $$;

ALTER TABLE pago
    ALTER COLUMN codigo_comprobante SET NOT NULL;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint c
        JOIN pg_class t ON c.conrelid = t.oid
        JOIN pg_namespace n ON n.oid = t.relnamespace
        WHERE n.nspname = current_schema()
          AND t.relname = 'pago'
          AND c.conname = 'uq_pago_codigo_comprobante'
    ) THEN
        ALTER TABLE pago
            ADD CONSTRAINT uq_pago_codigo_comprobante UNIQUE (codigo_comprobante);
    END IF;
END $$;

ALTER TABLE usuario
    ADD COLUMN IF NOT EXISTS must_change_password BOOLEAN NOT NULL DEFAULT FALSE;

DO $$
DECLARE
    v_con RECORD;
BEGIN
    FOR v_con IN
        SELECT c.conname
        FROM pg_constraint c
        JOIN pg_class t ON c.conrelid = t.oid
        JOIN pg_namespace n ON n.oid = t.relnamespace
        WHERE n.nspname = current_schema()
          AND t.relname = 'condicion_crediticia'
          AND c.contype = 'c'
          AND EXISTS (
              SELECT 1
              FROM pg_attribute a
              WHERE a.attrelid = t.oid
                AND a.attname = 'dia_pago'
                AND a.attnum = ANY(c.conkey)
          )
    LOOP
        EXECUTE format('ALTER TABLE condicion_crediticia DROP CONSTRAINT %I', v_con.conname);
    END LOOP;
END $$;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint c
        JOIN pg_class t ON c.conrelid = t.oid
        JOIN pg_namespace n ON n.oid = t.relnamespace
        WHERE n.nspname = current_schema()
          AND t.relname = 'condicion_crediticia'
          AND c.conname = 'chk_condicion_dia_pago'
    ) THEN
        ALTER TABLE condicion_crediticia
            ADD CONSTRAINT chk_condicion_dia_pago CHECK (dia_pago BETWEEN 1 AND 30);
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_cuota_fin_estado
    ON cuota (id_financiamiento, estado);

CREATE INDEX IF NOT EXISTS idx_item_corte_compra
    ON item_corte (id_compra)
    WHERE id_compra IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_item_corte_cuota
    ON item_corte (id_cuota)
    WHERE id_cuota IS NOT NULL;

-- B-08: Align seed purchase timestamps and matching audit timestamp with TF report.
UPDATE compra
SET fecha_hora = '2026-09-15 10:15:00'
WHERE id_compra = '66666666-6666-4666-8666-000000000001'
  AND codigo_ticket = 'REC-8102';

UPDATE auditoria
SET fecha_hora = '2026-09-15 10:15:00'
WHERE id_auditoria = 'eeeeeeee-eeee-4eee-8eee-000000000004'
  AND accion = 'REGISTRAR_COMPRA';

UPDATE compra
SET fecha_hora = '2026-10-12 11:15:00'
WHERE id_compra = '66666666-6666-4666-8666-000000000002'
  AND codigo_ticket = 'REC-8840';

UPDATE compra
SET fecha_hora = '2026-10-22 09:30:00'
WHERE id_compra = '66666666-6666-4666-8666-000000000004'
  AND codigo_ticket = 'REC-9010';

UPDATE compra
SET fecha_hora = '2026-08-20 16:10:00'
WHERE id_compra = '66666666-6666-4666-8666-000000000005'
  AND codigo_ticket = 'REC-7650';
