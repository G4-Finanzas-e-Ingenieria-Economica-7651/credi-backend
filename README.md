# Credi Backend (Spring Boot 3 + Java 21)

API REST multi-tenant de credito vecinal para bodegas de barrio en Peru (SI642 Finanzas e Ingenieria Economica).

## Tecnologias principales
- Java 21 y Spring Boot 3.5.7
- PostgreSQL 16 con migraciones Flyway (`V1` a `V5`)
- Autenticacion JWT sin estado, RBAC, control de tasa maxima BCRP e imputacion legal (Arts. 1221 y 1257 C.C.)
- Motor financiero determinista en base 360/30 (`Clock` inyectable)

## Pruebas y calidad local

```powershell
.\mvnw.cmd clean test jacoco:report checkstyle:check
```

## Despliegue en Render (Blueprint)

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
