# Depuración del backend

El depurador de Java (JDWP) se activa con la variable `JAVA_TOOL_OPTIONS`, que la JVM lee
siempre. No hace falta una imagen ni un compose especiales: sirve la imagen normal del
`Dockerfile` y también `./gradlew bootRun`.

```text
-agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=*:5005
```

Con `suspend=y` la aplicación espera al depurador antes de arrancar.

## Opción 1: perfil `local`, sin dependencias

El perfil `local` usa H2 en memoria y adaptadores en memoria: no necesita PostgreSQL ni Redis.
Las claves RSA siguen siendo obligatorias (ver `.env.example`).

```bash
SPRING_PROFILES_ACTIVE=local ./gradlew bootRun --debug-jvm
```

`--debug-jvm` abre el puerto `5005` y espera al depurador. También puedes lanzar
`ConsentidosApplication` en modo depuración desde el IDE.

## Opción 2: la imagen del backend

La imagen necesita PostgreSQL con el esquema ya aplicado por el repositorio
`consentidos-migrations`, Redis y las variables de [`.env.example`](.env.example)
(ver [DOCKER.md](DOCKER.md)).

```bash
docker build -t consentidos-backend .
docker run --rm -p 8080:8080 -p 127.0.0.1:5005:5005 --env-file .env \
  -e JAVA_TOOL_OPTIONS='-agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=*:5005' \
  consentidos-backend
```

El puerto `5005` se publica solo en `127.0.0.1`: JDWP no tiene autenticación y permite ejecutar
código en la JVM. Nunca lo actives en un entorno desplegado.

## Conectar el IDE

Configura un "Remote JVM Debug" (IntelliJ) o un `attach` (VS Code) contra `localhost:5005`.
En VS Code, `.vscode/launch.json`:

```json
{
  "version": "0.2.0",
  "configurations": [
    {
      "type": "java",
      "name": "Attach to backend",
      "request": "attach",
      "hostName": "localhost",
      "port": 5005
    }
  ]
}
```

## Problemas frecuentes

| Síntoma | Solución |
|---------|----------|
| El IDE no conecta | Comprueba que el log muestre `Listening for transport dt_socket at address: 5005` y que el puerto esté publicado |
| `Address already in use` en 5005 | Otro proceso usa el puerto: cambia el lado de la máquina, por ejemplo `-p 127.0.0.1:5006:5005` |
| El backend no arranca y nombra una variable | Falta esa variable en `.env` (las marcadas `obligatoria en entornos desplegados`) |
