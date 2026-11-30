# Credi Backend (Spring Boot 3 + Java 21)

API REST multi-tenant de credito vecinal para bodegas de barrio en Peru (SI642 Finanzas e Ingenieria Economica).

## Tecnologías
- Java 21, Spring Boot 3.5.7 (Spring Web, Spring Data JPA, Spring Security + JWT jjwt 0.12.6, Bean Validation)
- PostgreSQL 16 + Flyway (`V1` a `V5`), documentación OpenAPI con springdoc (Swagger UI)
- JUnit 5, JaCoCo y Checkstyle
- Docker (Eclipse Temurin 21 Alpine)
- Reglas: RBAC, tope BCRP, imputación legal (Arts. 1221 y 1257 C.C.), motor financiero determinista base 360/30 (`Clock` inyectable)

## Pruebas y calidad local
```powershell
.\mvnw.cmd clean test jacoco:report checkstyle:check   # 345 pruebas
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
