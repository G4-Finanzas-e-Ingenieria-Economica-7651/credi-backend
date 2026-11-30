INSERT INTO rol (nombre, descripcion) VALUES
('ADMIN_SISTEMA', 'Administrador del sistema encargado de tiendas, usuarios, topes BCRP y auditoria'),
('ADMIN_NEGOCIO', 'Administrador o tendero del comercio minorista afiliado'),
('CLIENTE', 'Cliente con linea de credito comercial asignada en un comercio');

INSERT INTO parametro_tasa (id_parametro, moneda, tipo_tasa, valor_maximo, vigente_desde, vigente_hasta, fuente) VALUES
('dddddddd-dddd-4ddd-8ddd-000000000001', 'PEN', 'COMPENSATORIA', 1.1413000000, '2026-05-01', '2026-10-31', 'Circular N. 0008-2021-BCRP (Semestre May-Oct 2026)'),
('dddddddd-dddd-4ddd-8ddd-000000000002', 'PEN', 'MORATORIA',     0.1712000000, '2026-05-01', '2026-10-31', 'Circular N. 0008-2021-BCRP (Semestre May-Oct 2026, 15% Tasa Maxima)'),
('dddddddd-dddd-4ddd-8ddd-000000000003', 'USD', 'COMPENSATORIA', 0.9984000000, '2026-05-01', '2026-10-31', 'Circular N. 0008-2021-BCRP (Semestre May-Oct 2026)'),
('dddddddd-dddd-4ddd-8ddd-000000000004', 'USD', 'MORATORIA',     0.1498000000, '2026-05-01', '2026-10-31', 'Circular N. 0008-2021-BCRP (Semestre May-Oct 2026, 15% Tasa Maxima)'),
('dddddddd-dddd-4ddd-8ddd-000000000005', 'PEN', 'COMPENSATORIA', 1.1468000000, '2026-11-01', '2027-04-30', 'Circular N. 0008-2021-BCRP (Semestre Nov 2026-Abr 2027)'),
('dddddddd-dddd-4ddd-8ddd-000000000006', 'PEN', 'MORATORIA',     0.1720000000, '2026-11-01', '2027-04-30', 'Circular N. 0008-2021-BCRP (Semestre Nov 2026-Abr 2027, 15% Tasa Maxima)'),
('dddddddd-dddd-4ddd-8ddd-000000000007', 'USD', 'COMPENSATORIA', 1.0314000000, '2026-11-01', '2027-04-30', 'Circular N. 0008-2021-BCRP (Semestre Nov 2026-Abr 2027)'),
('dddddddd-dddd-4ddd-8ddd-000000000008', 'USD', 'MORATORIA',     0.1547000000, '2026-11-01', '2027-04-30', 'Circular N. 0008-2021-BCRP (Semestre Nov 2026-Abr 2027, 15% Tasa Maxima)');

INSERT INTO tienda (id_tienda, ruc, razon_social, nombre_comercial, giro, direccion, telefono, estado, fecha_baja, created_at) VALUES
('11111111-1111-4111-8111-000000000001', '10459281731', 'Bodega Don Jose E.I.R.L.', 'Bodega Don Jose', 'Bodega', 'Av. Los Fresnos 410, SJL', '+51 987 654 100', 'ACTIVA', NULL, '2026-08-01 08:00:00'),
('11111111-1111-4111-8111-000000000002', '20604567812', 'Panaderia Santa Rosa S.A.C.', 'Panaderia Santa Rosa', 'Panaderia', 'Jr. Las Flores 218, SJL', '+51 987 654 200', 'ACTIVA', NULL, '2026-08-05 08:00:00'),
('11111111-1111-4111-8111-000000000003', '10712345671', 'Peluqueria Estilo Vecinal', 'Peluqueria Estilo Vecinal', 'Peluqueria', 'Av. Proceres 1120, SJL', '+51 987 654 300', 'ACTIVA', NULL, '2026-08-10 08:00:00'),
('11111111-1111-4111-8111-000000000004', '10468899123', 'Carniceria El Corral S.A.C.', 'Carniceria El Corral', 'Carniceria', 'Calle Los Pinos 340, SJL', '+51 987 654 400', 'ACTIVA', NULL, '2026-08-15 08:00:00'),
('11111111-1111-4111-8111-000000000005', '10405566778', 'Fruteria La Huerta E.I.R.L.', 'Fruteria La Huerta', 'Fruteria', 'Jr. Los Olivos 89, SJL', '+51 987 654 500', 'INACTIVA', '2026-09-30', '2026-07-15 08:00:00');

INSERT INTO usuario (id_usuario, id_rol, id_tienda, correo, nombre_completo, password_hash, estado, created_at) VALUES
('22222222-2222-4222-8222-000000000001', (SELECT id_rol FROM rol WHERE nombre = 'ADMIN_SISTEMA'), NULL, 'admin@credi.pe', 'Administrador General Credi', '$2a$10$Ep7Byhf931dPLNOQmI5JbOUg7ePFbeRZKTo5O8mj/Dz4REWd/7Usi', 'ACTIVO', '2026-07-01 08:00:00'),
('22222222-2222-4222-8222-000000000002', (SELECT id_rol FROM rol WHERE nombre = 'ADMIN_NEGOCIO'), '11111111-1111-4111-8111-000000000001', 'admin@donjose.pe', 'Jose Alberto Quispe Mamani', '$2a$10$vJbMGTkedzdfhYKsRM6wOu3yyo3tT7xZIuErcsOUDd1KLTAyaw7Oy', 'ACTIVO', '2026-08-01 08:05:00'),
('22222222-2222-4222-8222-000000000003', (SELECT id_rol FROM rol WHERE nombre = 'ADMIN_NEGOCIO'), '11111111-1111-4111-8111-000000000002', 'rosa@santarosa.pe', 'Rosa Elena Chavez Paredes', '$2a$10$7RZxK6ooJ2BMtfpRRtvz9OvWX2VPTiJaMWRN.Ed9j73bbwca0uLh6', 'ACTIVO', '2026-08-05 08:05:00'),
('22222222-2222-4222-8222-000000000004', (SELECT id_rol FROM rol WHERE nombre = 'ADMIN_NEGOCIO'), '11111111-1111-4111-8111-000000000003', 'luis@estilo.pe', 'Luis Fernando Gomez Rojas', '$2a$10$9FMGKAqcugsp48AcWexK1.Vs7g3zuxHbMKfZPko6QdC0wj2w79ZNq', 'ACTIVO', '2026-08-10 08:05:00'),
('22222222-2222-4222-8222-000000000005', (SELECT id_rol FROM rol WHERE nombre = 'ADMIN_NEGOCIO'), '11111111-1111-4111-8111-000000000004', 'ana@elcorral.pe', 'Ana Lucia Vargas Mendoza', '$2a$10$ylFbzgcwhTEZLMHgpFpnQuOvnMGpzxPvA3kaMq/BkBe9sjpSnPr4a', 'ACTIVO', '2026-08-15 08:05:00'),
('22222222-2222-4222-8222-000000000006', (SELECT id_rol FROM rol WHERE nombre = 'ADMIN_NEGOCIO'), '11111111-1111-4111-8111-000000000005', 'huerta@lahuerta.pe', 'Carlos Enrique Diaz Huerta', '$2a$10$F5JVZTYYzFpx6HBlJyFlseu4loZKSQN9.ZF034Fku43IMrBckOcuu', 'INACTIVO', '2026-07-15 08:05:00'),
('22222222-2222-4222-8222-000000000007', (SELECT id_rol FROM rol WHERE nombre = 'CLIENTE'), '11111111-1111-4111-8111-000000000001', 'maria.mendoza', 'Maria Isabel Mendoza Flores', '$2a$10$g./MtFTsvBsKDPLJ7RuyYeUQrFi1N.yilAIZBDlq/rr.F7CZbFq66', 'ACTIVO', '2026-09-01 09:00:00'),
('22222222-2222-4222-8222-000000000008', (SELECT id_rol FROM rol WHERE nombre = 'CLIENTE'), '11111111-1111-4111-8111-000000000001', 'carlos.ramos', 'Carlos Alberto Ramos Silva', '$2a$10$le9IqcMU/ClTOKRlNNH3X.aMqN3WxDq0ivfYWv1LUwHWrB9SrNwEi', 'ACTIVO', '2026-09-01 09:30:00'),
('22222222-2222-4222-8222-000000000009', (SELECT id_rol FROM rol WHERE nombre = 'CLIENTE'), '11111111-1111-4111-8111-000000000001', 'jorge.benitez', 'Jorge Luis Benitez Prado', '$2a$10$an1x4kDvRs/HsRyt4YQIHu922nM3zG2ASVfArmR8.OGnuLj3tGXr6', 'ACTIVO', '2026-08-01 09:00:00');

INSERT INTO producto_servicio (id_producto, id_tienda, codigo, descripcion, marca, proveedor, categoria, unidad_medida, imagen_url, precio_contado, precio_credito, permite_pago_unico, permite_cuotas, estado) VALUES
('55555555-5555-4555-8555-000000000001', '11111111-1111-4111-8111-000000000001', 'ABA-001', 'Arroz superior 5 kg', 'Costeno', 'Distribuidora Norte', 'Abarrotes', 'Bolsa', '/assets/products/aba-001.svg', 23.50, 24.50, TRUE, TRUE, 'ACTIVO'),
('55555555-5555-4555-8555-000000000002', '11111111-1111-4111-8111-000000000001', 'ABA-014', 'Aceite vegetal 1 L', 'Primor', 'Distribuidora Norte', 'Abarrotes', 'Botella', '/assets/products/aba-014.svg', 10.50, 11.00, TRUE, TRUE, 'ACTIVO'),
('55555555-5555-4555-8555-000000000003', '11111111-1111-4111-8111-000000000001', 'LAC-003', 'Leche evaporada 400 g', 'Gloria', 'Lacteos del Sur', 'Lacteos', 'Lata', '/assets/products/lac-003.svg', 4.00, 4.20, TRUE, TRUE, 'ACTIVO'),
('55555555-5555-4555-8555-000000000004', '11111111-1111-4111-8111-000000000001', 'ABA-022', 'Azucar rubia 1 kg', 'Cartavio', 'Distribuidora Norte', 'Abarrotes', 'Bolsa', '/assets/products/aba-022.svg', 4.20, 4.50, TRUE, FALSE, 'ACTIVO'),
('55555555-5555-4555-8555-000000000005', '11111111-1111-4111-8111-000000000001', 'BEB-010', 'Gaseosa 3 L', 'Inca Kola', 'Bebidas Lima', 'Bebidas', 'Botella', '/assets/products/beb-010.svg', 11.00, 11.50, TRUE, FALSE, 'BAJA');

INSERT INTO cliente (id_cliente, id_tienda, id_usuario, codigo_cliente, tipo_documento, numero_documento, nombres, apellidos, telefono, direccion, estado, created_at) VALUES
('33333333-3333-4333-8333-000000000001', '11111111-1111-4111-8111-000000000001', '22222222-2222-4222-8222-000000000007', 'CLI-001', 'DNI', '72819043', 'Maria Isabel', 'Mendoza Flores', '+51 987 654 321', 'Av. Los Fresnos 452, dpto. 201', 'ACTIVO', '2026-09-01 09:00:00'),
('33333333-3333-4333-8333-000000000002', '11111111-1111-4111-8111-000000000001', '22222222-2222-4222-8222-000000000008', 'CLI-002', 'DNI', '41526374', 'Carlos Alberto', 'Ramos Silva', '+51 987 654 322', 'Jr. Las Begonias 180, SJL', 'ACTIVO', '2026-09-01 09:30:00'),
('33333333-3333-4333-8333-000000000003', '11111111-1111-4111-8111-000000000001', '22222222-2222-4222-8222-000000000009', 'CLI-003', 'DNI', '10928374', 'Jorge Luis', 'Benitez Prado', '+51 987 654 323', 'Av. Canto Grande 615, SJL', 'BLOQUEADO', '2026-08-01 09:00:00');

INSERT INTO condicion_crediticia (
    id_condicion, id_cliente, moneda, limite_credito, plazo_max_meses, dia_corte, hora_corte, dia_pago,
    tipo_tasa_comp, periodo_tasa_comp, tasa_comp, capitalizacion_dias_comp,
    tipo_tasa_mora, periodo_tasa_mora, tasa_mora, capitalizacion_dias_mora,
    acepta_ley_27291, vigente_desde, vigente_hasta
) VALUES
('44444444-4444-4444-8444-000000000001', '33333333-3333-4333-8333-000000000001', 'PEN', 500.00, 3, 25, '23:59:00', 5, 'EFECTIVA', 'ANUAL', 0.1850000000, NULL, 'EFECTIVA', 'ANUAL', 0.0350000000, NULL, TRUE, '2026-09-01 09:00:00', NULL),
('44444444-4444-4444-8444-000000000002', '33333333-3333-4333-8333-000000000002', 'PEN', 800.00, 6, 25, '23:59:00', 5, 'EFECTIVA', 'ANUAL', 0.1850000000, NULL, 'EFECTIVA', 'ANUAL', 0.0350000000, NULL, TRUE, '2026-09-01 09:30:00', NULL),
('44444444-4444-4444-8444-000000000003', '33333333-3333-4333-8333-000000000003', 'PEN', 300.00, 3, 25, '23:59:00', 5, 'EFECTIVA', 'ANUAL', 0.1850000000, NULL, 'EFECTIVA', 'ANUAL', 0.0350000000, NULL, TRUE, '2026-08-01 09:00:00', NULL);

INSERT INTO compra (id_compra, id_cliente, id_usuario_registro, codigo_ticket, descripcion_resumen, fecha_hora, moneda, modalidad, numero_cuotas, total_credito, estado) VALUES
('66666666-6666-4666-8666-000000000001', '33333333-3333-4333-8333-000000000001', '22222222-2222-4222-8222-000000000002', 'REC-8102', 'Azucar y harina', '2026-09-15 11:20:00', 'PEN', 'CUOTAS', 3, 300.00, 'REGISTRADA'),
('66666666-6666-4666-8666-000000000002', '33333333-3333-4333-8333-000000000001', '22222222-2222-4222-8222-000000000002', 'REC-8840', 'Detergente, papel y galletas', '2026-10-12 16:40:00', 'PEN', 'PAGO_UNICO', 1, 38.50, 'REGISTRADA'),
('66666666-6666-4666-8666-000000000003', '33333333-3333-4333-8333-000000000001', '22222222-2222-4222-8222-000000000002', 'REC-8921', 'Arroz, aceite y leche', '2026-10-20 18:42:00', 'PEN', 'CUOTAS', 3, 71.70, 'REGISTRADA'),
('66666666-6666-4666-8666-000000000004', '33333333-3333-4333-8333-000000000002', '22222222-2222-4222-8222-000000000002', 'REC-9010', 'Canasta de abarrotes familiar', '2026-10-22 10:15:00', 'PEN', 'PAGO_UNICO', 1, 250.00, 'CANCELADA'),
('66666666-6666-4666-8666-000000000005', '33333333-3333-4333-8333-000000000003', '22222222-2222-4222-8222-000000000002', 'REC-7650', 'Canasta basica mensual', '2026-08-20 14:30:00', 'PEN', 'PAGO_UNICO', 1, 300.00, 'REGISTRADA');

INSERT INTO detalle_compra (id_detalle, id_compra, numero_linea, id_producto, cantidad, precio_unitario_credito, subtotal) VALUES
('77777777-7777-4777-8777-000000000001', '66666666-6666-4666-8666-000000000001', 1, '55555555-5555-4555-8555-000000000001', 10.000, 24.50, 245.00),
('77777777-7777-4777-8777-000000000002', '66666666-6666-4666-8666-000000000001', 2, '55555555-5555-4555-8555-000000000002', 5.000, 11.00, 55.00),
('77777777-7777-4777-8777-000000000003', '66666666-6666-4666-8666-000000000002', 1, '55555555-5555-4555-8555-000000000002', 3.500, 11.00, 38.50),
('77777777-7777-4777-8777-000000000004', '66666666-6666-4666-8666-000000000003', 1, '55555555-5555-4555-8555-000000000001', 1.000, 24.50, 24.50),
('77777777-7777-4777-8777-000000000005', '66666666-6666-4666-8666-000000000003', 2, '55555555-5555-4555-8555-000000000002', 2.000, 11.00, 22.00),
('77777777-7777-4777-8777-000000000006', '66666666-6666-4666-8666-000000000003', 3, '55555555-5555-4555-8555-000000000003', 6.000, 4.20, 25.20),
('77777777-7777-4777-8777-000000000007', '66666666-6666-4666-8666-000000000004', 1, '55555555-5555-4555-8555-000000000001', 8.000, 24.50, 196.00),
('77777777-7777-4777-8777-000000000008', '66666666-6666-4666-8666-000000000004', 2, '55555555-5555-4555-8555-000000000004', 12.000, 4.50, 54.00),
('77777777-7777-4777-8777-000000000009', '66666666-6666-4666-8666-000000000005', 1, '55555555-5555-4555-8555-000000000001', 10.000, 24.50, 245.00),
('77777777-7777-4777-8777-000000000010', '66666666-6666-4666-8666-000000000005', 2, '55555555-5555-4555-8555-000000000002', 5.000, 11.00, 55.00);

INSERT INTO financiamiento (id_financiamiento, id_compra, capital_inicial, dias_gracia, capital_capitalizado, tasa_mensual, fecha_primer_pago, numero_cuotas, cuota_constante) VALUES
('88888888-8888-4888-8888-000000000001', '66666666-6666-4666-8666-000000000001', 300.00, 20, 302.84, 0.0142457484, '2026-11-05', 3, 103.84),
('88888888-8888-4888-8888-000000000002', '66666666-6666-4666-8666-000000000003', 71.70, 16, 72.24, 0.0142457484, '2026-12-05', 3, 24.77);

INSERT INTO cuota (id_cuota, id_financiamiento, numero_cuota, fecha_vencimiento, capital, interes, importe, saldo_insoluto, estado) VALUES
('99999999-9999-4999-8999-000000000001', '88888888-8888-4888-8888-000000000001', 1, '2026-11-05', 99.53, 4.31, 103.84, 203.31, 'EXIGIBLE'),
('99999999-9999-4999-8999-000000000002', '88888888-8888-4888-8888-000000000001', 2, '2026-12-05', 100.94, 2.90, 103.84, 102.37, 'PENDIENTE'),
('99999999-9999-4999-8999-000000000003', '88888888-8888-4888-8888-000000000001', 3, '2027-01-05', 102.37, 1.46, 103.83, 0.00, 'PENDIENTE'),
('99999999-9999-4999-8999-000000000004', '88888888-8888-4888-8888-000000000002', 1, '2026-12-05', 23.74, 1.03, 24.77, 48.50, 'PENDIENTE'),
('99999999-9999-4999-8999-000000000005', '88888888-8888-4888-8888-000000000002', 2, '2027-01-05', 24.08, 0.69, 24.77, 24.42, 'PENDIENTE'),
('99999999-9999-4999-8999-000000000006', '88888888-8888-4888-8888-000000000002', 3, '2027-02-05', 24.42, 0.35, 24.77, 0.00, 'PENDIENTE');

INSERT INTO corte (id_corte, id_cliente, fecha_hora_corte, fecha_pago, capital_exigible, interes_compensatorio, total_corte, estado) VALUES
('aaaaaaaa-aaaa-4aaa-8aaa-000000000001', '33333333-3333-4333-8333-000000000001', '2026-10-25 23:59:00', '2026-11-05', 138.03, 4.75, 142.78, 'VENCIDO'),
('aaaaaaaa-aaaa-4aaa-8aaa-000000000002', '33333333-3333-4333-8333-000000000002', '2026-10-25 23:59:00', '2026-11-05', 250.00, 1.66, 251.66, 'PAGADO'),
('aaaaaaaa-aaaa-4aaa-8aaa-000000000003', '33333333-3333-4333-8333-000000000003', '2026-08-25 23:59:00', '2026-09-05', 300.00, 2.27, 302.27, 'VENCIDO');

INSERT INTO item_corte (id_item_corte, id_corte, id_compra, id_cuota, tipo_item, capital, interes, total) VALUES
('bbbbbbbb-bbbb-4bbb-8bbb-000000000001', 'aaaaaaaa-aaaa-4aaa-8aaa-000000000001', NULL, '99999999-9999-4999-8999-000000000001', 'CUOTA', 99.53, 4.31, 103.84),
('bbbbbbbb-bbbb-4bbb-8bbb-000000000002', 'aaaaaaaa-aaaa-4aaa-8aaa-000000000001', '66666666-6666-4666-8666-000000000002', NULL, 'COMPRA', 38.50, 0.44, 38.94),
('bbbbbbbb-bbbb-4bbb-8bbb-000000000003', 'aaaaaaaa-aaaa-4aaa-8aaa-000000000002', '66666666-6666-4666-8666-000000000004', NULL, 'COMPRA', 250.00, 1.66, 251.66),
('bbbbbbbb-bbbb-4bbb-8bbb-000000000004', 'aaaaaaaa-aaaa-4aaa-8aaa-000000000003', '66666666-6666-4666-8666-000000000005', NULL, 'COMPRA', 300.00, 2.27, 302.27);

INSERT INTO pago (id_pago, id_corte, id_usuario_registro, fecha_hora, monto_total, interes_moratorio, interes_compensatorio, capital, medio_pago, nro_operacion) VALUES
('cccccccc-cccc-4ccc-8ccc-000000000001', 'aaaaaaaa-aaaa-4aaa-8aaa-000000000002', '22222222-2222-4222-8222-000000000002', '2026-11-05 17:15:00', 251.66, 0.00, 1.66, 250.00, 'EFECTIVO', NULL);

INSERT INTO auditoria (id_auditoria, id_usuario, id_tienda, fecha_hora, accion, entidad, id_registro, detalle_json) VALUES
('eeeeeeee-eeee-4eee-8eee-000000000001', '22222222-2222-4222-8222-000000000001', '11111111-1111-4111-8111-000000000001', '2026-08-01 08:00:00', 'CREAR_TIENDA', 'TIENDA', '11111111-1111-4111-8111-000000000001', '{"ruc":"10459281731","nombre":"Bodega Don Jose"}'::jsonb),
('eeeeeeee-eeee-4eee-8eee-000000000002', '22222222-2222-4222-8222-000000000001', '11111111-1111-4111-8111-000000000005', '2026-09-30 18:00:00', 'BAJA_TIENDA', 'TIENDA', '11111111-1111-4111-8111-000000000005', '{"fechaBaja":"2026-09-30"}'::jsonb),
('eeeeeeee-eeee-4eee-8eee-000000000003', '22222222-2222-4222-8222-000000000002', '11111111-1111-4111-8111-000000000001', '2026-09-01 09:00:00', 'ACTIVAR_CREDITO', 'CLIENTE', '33333333-3333-4333-8333-000000000001', '{"codigoCliente":"CLI-001","limite":500.00,"moneda":"PEN","aceptaLey27291":true}'::jsonb),
('eeeeeeee-eeee-4eee-8eee-000000000004', '22222222-2222-4222-8222-000000000002', '11111111-1111-4111-8111-000000000001', '2026-09-15 11:20:00', 'REGISTRAR_COMPRA', 'COMPRA', '66666666-6666-4666-8666-000000000001', '{"ticket":"REC-8102","modalidad":"CUOTAS","cuotas":3,"total":300.00}'::jsonb),
('eeeeeeee-eeee-4eee-8eee-000000000005', '22222222-2222-4222-8222-000000000002', '11111111-1111-4111-8111-000000000001', '2026-10-20 18:42:00', 'REGISTRAR_COMPRA', 'COMPRA', '66666666-6666-4666-8666-000000000003', '{"ticket":"REC-8921","modalidad":"CUOTAS","cuotas":3,"total":71.70}'::jsonb),
('eeeeeeee-eeee-4eee-8eee-000000000006', '22222222-2222-4222-8222-000000000002', '11111111-1111-4111-8111-000000000001', '2026-10-25 23:59:00', 'GENERAR_CORTE', 'CORTE', 'aaaaaaaa-aaaa-4aaa-8aaa-000000000001', '{"cliente":"CLI-001","totalCorte":142.78}'::jsonb),
('eeeeeeee-eeee-4eee-8eee-000000000007', '22222222-2222-4222-8222-000000000002', '11111111-1111-4111-8111-000000000001', '2026-11-05 17:15:00', 'REGISTRAR_PAGO', 'PAGO', 'cccccccc-cccc-4ccc-8ccc-000000000001', '{"cliente":"CLI-002","montoTotal":251.66,"medioPago":"EFECTIVO"}'::jsonb);
