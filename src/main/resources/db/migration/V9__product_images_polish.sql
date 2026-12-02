-- Update appliance catalog thumbnails from default placeholder to dedicated studio product photos.

UPDATE producto_servicio
SET imagen_url = '/assets/products/licuadora-oster.jpg'
WHERE id_producto = '55555555-5555-4555-8555-000000000302'
  AND codigo = 'ELE-001';

UPDATE producto_servicio
SET imagen_url = '/assets/products/cocina-mesa-4h.jpg'
WHERE id_producto = '55555555-5555-4555-8555-000000000303'
  AND codigo = 'ELE-002';

UPDATE producto_servicio
SET imagen_url = '/assets/products/frigobar-93l.jpg'
WHERE id_producto = '55555555-5555-4555-8555-000000000304'
  AND codigo = 'ELE-003';
