-- Expand catalog with verified real JPEG thumbnails, weighted/volume units, installment-only items,
-- zero-surcharge credit items, services, and Store B (Panaderia Santa Rosa) catalog.

UPDATE producto_servicio
SET imagen_url = '/assets/products/arroz-superior.jpg'
WHERE id_producto = '55555555-5555-4555-8555-000000000001'
  AND codigo = 'ABA-001';

UPDATE producto_servicio
SET imagen_url = '/assets/products/aceite-vegetal.jpg'
WHERE id_producto = '55555555-5555-4555-8555-000000000002'
  AND codigo = 'ABA-014';

UPDATE producto_servicio
SET imagen_url = '/assets/products/leche-evaporada.jpg'
WHERE id_producto = '55555555-5555-4555-8555-000000000003'
  AND codigo = 'LAC-003';

UPDATE producto_servicio
SET imagen_url = '/assets/products/azucar-rubia.jpg'
WHERE id_producto = '55555555-5555-4555-8555-000000000004'
  AND codigo = 'ABA-022';

UPDATE producto_servicio
SET imagen_url = '/assets/products/gaseosa-3l.jpg'
WHERE id_producto = '55555555-5555-4555-8555-000000000005'
  AND codigo = 'BEB-010';

INSERT INTO producto_servicio (
    id_producto, id_tienda, codigo, descripcion, marca, proveedor, categoria,
    unidad_medida, imagen_url, precio_contado, precio_credito,
    permite_pago_unico, permite_cuotas, estado
) VALUES
-- Store A: Bodega Don Jose (11111111-1111-4111-8111-000000000001)
('55555555-5555-4555-8555-000000000006', '11111111-1111-4111-8111-000000000001', 'ABA-002', 'Fideos tallarin 500 g', 'Don Vittorio', 'Distribuidora Norte', 'Abarrotes', 'Paquete', '/assets/products/fideos-tallarin.jpg', 3.20, 3.50, TRUE, TRUE, 'ACTIVO'),
('55555555-5555-4555-8555-000000000007', '11111111-1111-4111-8111-000000000001', 'ABA-003', 'Atun filete en conserva 170 g', 'Florida', 'Distribuidora Norte', 'Abarrotes', 'Lata', '/assets/products/atun-conserva.jpg', 5.80, 6.20, TRUE, TRUE, 'ACTIVO'),
('55555555-5555-4555-8555-000000000008', '11111111-1111-4111-8111-000000000001', 'ABA-004', 'Avena tradicional 500 g', 'Quaker', 'Distribuidora Norte', 'Abarrotes', 'Bolsa', '/assets/products/avena-tradicional.jpg', 4.80, 5.00, TRUE, TRUE, 'ACTIVO'),
('55555555-5555-4555-8555-000000000009', '11111111-1111-4111-8111-000000000001', 'ABA-005', 'Harina sin preparar 1 kg', 'Blanca Flor', 'Distribuidora Norte', 'Abarrotes', 'Bolsa', '/assets/products/harina-sin-preparar.jpg', 5.50, 5.80, TRUE, TRUE, 'ACTIVO'),
('55555555-5555-4555-8555-000000000010', '11111111-1111-4111-8111-000000000001', 'ABA-006', 'Cafe instantaneo 190 g', 'Nescafe', 'Distribuidora Norte', 'Abarrotes', 'Unidad', '/assets/products/cafe-instantaneo.jpg', 18.50, 19.50, TRUE, TRUE, 'ACTIVO'),
('55555555-5555-4555-8555-000000000011', '11111111-1111-4111-8111-000000000001', 'ABA-007', 'Galletas soda pack x6', 'San Jorge', 'Distribuidora Norte', 'Abarrotes', 'Paquete', '/assets/products/galletas-soda.jpg', 4.20, 4.50, TRUE, FALSE, 'ACTIVO'),
('55555555-5555-4555-8555-000000000012', '11111111-1111-4111-8111-000000000001', 'ABA-030', 'Lentejas bebe x Kg', 'Costeno', 'Distribuidora Norte', 'Abarrotes', 'Kg', '/assets/products/lentejas-bebe.jpg', 9.00, 9.50, TRUE, TRUE, 'ACTIVO'),
('55555555-5555-4555-8555-000000000013', '11111111-1111-4111-8111-000000000001', 'ABA-031', 'Frejol canario x Kg', 'Costeno', 'Distribuidora Norte', 'Abarrotes', 'Kg', '/assets/products/frejol-canario.jpg', 9.80, 10.40, TRUE, TRUE, 'ACTIVO'),
('55555555-5555-4555-8555-000000000014', '11111111-1111-4111-8111-000000000001', 'ABA-050', 'Saco de arroz mayorista 50 kg', 'Costeno', 'Distribuidora Norte', 'Abarrotes', 'Bolsa', '/assets/products/saco-arroz-50kg.jpg', 175.00, 185.00, FALSE, TRUE, 'ACTIVO'),
('55555555-5555-4555-8555-000000000015', '11111111-1111-4111-8111-000000000001', 'LAC-004', 'Yogurt frutado 1 L', 'Gloria', 'Lacteos del Sur', 'Lacteos', 'Litro', '/assets/products/yogurt-frutado.jpg', 6.80, 7.20, TRUE, TRUE, 'ACTIVO'),
('55555555-5555-4555-8555-000000000016', '11111111-1111-4111-8111-000000000001', 'LAC-005', 'Mantequilla con sal 200 g', 'Gloria', 'Lacteos del Sur', 'Lacteos', 'Paquete', '/assets/products/mantequilla-sal.jpg', 7.50, 7.90, TRUE, TRUE, 'ACTIVO'),
('55555555-5555-4555-8555-000000000017', '11111111-1111-4111-8111-000000000001', 'LAC-008', 'Queso fresco artesanal x Kg', 'Laive', 'Lacteos del Sur', 'Lacteos', 'Kg', '/assets/products/queso-fresco.jpg', 19.00, 20.00, TRUE, FALSE, 'ACTIVO'),
('55555555-5555-4555-8555-000000000018', '11111111-1111-4111-8111-000000000001', 'LAC-009', 'Huevos pardos bandeja x30', 'La Calera', 'Granja Lima', 'Lacteos', 'Paquete', '/assets/products/huevos-pardos.jpg', 18.00, 18.00, TRUE, TRUE, 'ACTIVO'),
('55555555-5555-4555-8555-000000000019', '11111111-1111-4111-8111-000000000001', 'BEB-002', 'Agua mineral 2.5 L', 'San Luis', 'Bebidas Lima', 'Bebidas', 'Botella', '/assets/products/agua-mineral.jpg', 3.00, 3.20, TRUE, FALSE, 'ACTIVO'),
('55555555-5555-4555-8555-000000000020', '11111111-1111-4111-8111-000000000001', 'BEB-003', 'Nectar de durazno 1 L', 'Frugos', 'Bebidas Lima', 'Bebidas', 'Litro', '/assets/products/nectar-durazno.jpg', 4.60, 4.90, TRUE, TRUE, 'ACTIVO'),
('55555555-5555-4555-8555-000000000021', '11111111-1111-4111-8111-000000000001', 'LIM-001', 'Detergente en polvo 800 g', 'Opal', 'Limpieza Total', 'Limpieza', 'Bolsa', '/assets/products/detergente-polvo.jpg', 9.20, 9.80, TRUE, TRUE, 'ACTIVO'),
('55555555-5555-4555-8555-000000000022', '11111111-1111-4111-8111-000000000001', 'LIM-002', 'Lejia tradicional 1 L', 'Clorox', 'Limpieza Total', 'Limpieza', 'Botella', '/assets/products/lejia-tradicional.jpg', 4.50, 4.80, TRUE, FALSE, 'ACTIVO'),
('55555555-5555-4555-8555-000000000023', '11111111-1111-4111-8111-000000000001', 'LIM-003', 'Papel higienico x12 rollos', 'Elite', 'Limpieza Total', 'Limpieza', 'Paquete', '/assets/products/papel-higienico.jpg', 15.50, 16.50, TRUE, TRUE, 'ACTIVO'),
('55555555-5555-4555-8555-000000000024', '11111111-1111-4111-8111-000000000001', 'LIM-015', 'Lavavajillas pasta 900 g', 'Sapolio', 'Limpieza Total', 'Limpieza', 'Unidad', '/assets/products/lavavajillas-pasta.jpg', 7.50, 8.00, TRUE, FALSE, 'BAJA'),
('55555555-5555-4555-8555-000000000025', '11111111-1111-4111-8111-000000000001', 'CUI-001', 'Shampoo familiar 750 ml', 'Sedal', 'Distribuidora Centro', 'Otros', 'Botella', '/assets/products/shampoo-familiar.jpg', 16.00, 17.00, TRUE, TRUE, 'ACTIVO'),
('55555555-5555-4555-8555-000000000026', '11111111-1111-4111-8111-000000000001', 'PAN-010', 'Paneton tradicional en caja 900 g', 'Donofrio', 'Distribuidora Norte', 'Panadería', 'Unidad', '/assets/products/paneton-caja.jpg', 26.00, 28.00, FALSE, TRUE, 'ACTIVO'),
('55555555-5555-4555-8555-000000000027', '11111111-1111-4111-8111-000000000001', 'CUI-002', 'Jabon de tocador pack x3', 'Protex', 'Distribuidora Centro', 'Otros', 'Paquete', '/assets/products/jabon-tocador.jpg', 8.50, 9.00, TRUE, TRUE, 'ACTIVO'),
('55555555-5555-4555-8555-000000000028', '11111111-1111-4111-8111-000000000001', 'CUI-003', 'Pasta dental familiar 150 ml', 'Colgate', 'Distribuidora Centro', 'Otros', 'Unidad', '/assets/products/pasta-dental.jpg', 6.50, 7.00, TRUE, TRUE, 'ACTIVO'),
('55555555-5555-4555-8555-000000000029', '11111111-1111-4111-8111-000000000001', 'SRV-001', 'Recarga movil todo operador', 'Credi Movil', 'Operadores Peru', 'Otros', 'Servicio', '/assets/products/recarga-movil.jpg', 10.00, 10.50, TRUE, FALSE, 'ACTIVO'),

-- Store B: Panaderia Santa Rosa (11111111-1111-4111-8111-000000000002)
('55555555-5555-4555-8555-000000000101', '11111111-1111-4111-8111-000000000002', 'PAN-001', 'Pan frances artesanal', 'Horno Santa Rosa', 'Produccion Propia', 'Panadería', 'Bolsa', '/assets/products/pan-frances.jpg', 3.00, 3.20, TRUE, FALSE, 'ACTIVO'),
('55555555-5555-4555-8555-000000000102', '11111111-1111-4111-8111-000000000002', 'PAN-002', 'Pan yema tradicional', 'Horno Santa Rosa', 'Produccion Propia', 'Panadería', 'Bolsa', '/assets/products/pan-yema.jpg', 4.00, 4.20, TRUE, FALSE, 'ACTIVO'),
('55555555-5555-4555-8555-000000000103', '11111111-1111-4111-8111-000000000002', 'PAN-003', 'Torta tres leches entera', 'Horno Santa Rosa', 'Produccion Propia', 'Panadería', 'Unidad', '/assets/products/torta-tres-leches.jpg', 45.00, 48.00, TRUE, TRUE, 'ACTIVO'),
('55555555-5555-4555-8555-000000000104', '11111111-1111-4111-8111-000000000002', 'PAN-004', 'Empanada de carne horneada', 'Horno Santa Rosa', 'Produccion Propia', 'Panadería', 'Unidad', '/assets/products/empanada-carne.jpg', 4.50, 4.80, TRUE, FALSE, 'ACTIVO'),
('55555555-5555-4555-8555-000000000105', '11111111-1111-4111-8111-000000000002', 'PAN-005', 'Cafe pasado 1 L', 'Horno Santa Rosa', 'Produccion Propia', 'Bebidas', 'Litro', '/assets/products/cafe-pasado.jpg', 12.00, 12.50, TRUE, TRUE, 'ACTIVO'),
('55555555-5555-4555-8555-000000000106', '11111111-1111-4111-8111-000000000002', 'PAN-006', 'Bizcocho chancay tradicional', 'Horno Santa Rosa', 'Produccion Propia', 'Panadería', 'Paquete', '/assets/products/bizcocho-chancay.jpg', 5.50, 5.80, TRUE, FALSE, 'ACTIVO');
