# Credi Backend (Spring Boot 3 + Java 21)

API REST multi-tenant de credito vecinal para bodegas de barrio en Peru (SI642 Finanzas e Ingenieria Economica).

## Tecnologías
- Java 21, Spring Boot 3.5.7 (Spring Web, Spring Data JPA, Spring Security + JWT jjwt 0.12.6, Bean Validation)
- PostgreSQL 16 + Flyway (`V1` a `V8`), documentación OpenAPI con springdoc (Swagger UI)
- JUnit 5, JaCoCo y Checkstyle
- Docker (Eclipse Temurin 21 Alpine)
- Reglas: RBAC, tope BCRP, imputación legal (Arts. 1221 y 1257 C.C.), motor financiero determinista base 360/30 (`Clock` inyectable)

## Pruebas y calidad local
```powershell
.\mvnw.cmd clean test jacoco:report checkstyle:check   # 382 pruebas
```

## Despliegue en la nube (Render)
- Frontend (Static Site): https://credi-frontend-frhm.onrender.com
- Backend (Web Service Docker): https://credi-backend-5fir.onrender.com
  - Healthcheck: https://credi-backend-5fir.onrender.com/api/health
  - Topes BCRP vigentes: https://credi-backend-5fir.onrender.com/api/rate-caps/active?currency=PEN
  - Swagger UI: https://credi-backend-5fir.onrender.com/swagger/index.html
- Base de datos: PostgreSQL 16 gestionado en Render (`credi-postgres`, Oregon, Flyway V1 a V5); proyecto respaldo en Supabase us-east-1.

## Credenciales demo
| Perfil | Usuario | Clave |
|---|---|---|
| Tienda (Bodega Don José) | admin@donjose.pe | TiendaDonJose2026! |
| Cliente (con corte vencido) | maria.mendoza | ClienteMaria2026! |
| Cliente (al día) | carlos.ramos | ClienteCarlos2026! |
| Admin del sistema | admin@credi.pe | AdminCredi2026! |

## Blueprint de Render (`render.yaml`)

Este repositorio incluye `render.yaml` para aprovisionar automaticamente:
1. Base de datos PostgreSQL gestionada (`credi-postgres`).
2. Servicio Docker (`credi-backend`) con perfil `prod`, migraciones Flyway automaticas y healthcheck en `/api/health`.

Variables principales de entorno:
- `SPRING_PROFILES_ACTIVE=prod`
- `DB_HOST`, `DB_PORT`, `DB_NAME`, `DATABASE_USERNAME`, `DATABASE_PASSWORD` (o `DATABASE_URL` completo si usas Supabase/PostgreSQL externo)
- `DB_SSLMODE` (`prefer` en Render interno o `require` en PostgreSQL externo)
- `JWT_SECRET` (clave HS256 generada automaticamente en Render)
- `CORS_ALLOWED_ORIGINS` (URL del frontend desplegado)
- `CREDI_CLOCK_FIXED_INSTANT` (opcional para demo determinista; vacio en produccion real)
- `CREDI_CLOCK_FIXED_DATE` (opcional, `yyyy-MM-dd`: fija solo la fecha y deja la hora real de Lima; se ignora si hay `CREDI_CLOCK_FIXED_INSTANT`)
- `CREDI_DEMO_ENABLED` y `CREDI_DEMO_KEY` (opcionales, modo presentador; ver abajo)

## Modo presentador (reinicio de la base para demos)
Con `CREDI_DEMO_ENABLED=true` y una `CREDI_DEMO_KEY` de al menos 12 caracteres se habilita `/api/demo/**` (oculto en Swagger; cada llamada exige el header `X-Demo-Key`). Sin esas variables responde 404. Los intentos con clave incorrecta se limitan por IP (10 por minuto). La exportación completa `GET /api/demo/snapshot` solo existe con `CREDI_DEMO_SNAPSHOT_ENABLED=true` (para regenerar `baseline-seed.json` en local).
- `POST /api/demo/reset`: restaura los datos semilla (`src/main/resources/demo/baseline-seed.json`). Con `CREDI_DEMO_BASELINE=expo` restaura `baseline-expo.json`: la misma historia movida 23 días (para usar con `CREDI_CLOCK_FIXED_DATE=2026-12-03`, días de corte 17 y pago 28, mismas cifras) más CLI-005 con un ciclo cerrado el 02/12 para generar su lista en vivo. Se regenera con `python scripts/demo/build-expo-baseline.py`.
- `PUT /api/demo/checkpoints/{nombre}?step=N` y `POST /api/demo/checkpoints/{nombre}/restore`: guardan y restauran puntos intermedios (la consola `/demo` del frontend los usa por paso).
- `GET /api/demo/status` y `GET /api/demo/snapshot`.

La restauración ocurre en una sola transacción (TRUNCATE + reinserción en orden de llaves foráneas + secuencias) y limpia la caché de exposición. Desde la terminal: `.\scripts\demo-reset.ps1` (semilla) o `.\scripts\demo-reset.ps1 -Paso 7`. Si cambia el esquema, regenera el baseline con `GET /api/demo/snapshot` sobre una base recién migrada.
