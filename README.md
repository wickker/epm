# EPM POC App — Local Dev Guide

WildFly 26 CRUD app for the TrueWatch EPM POC.
Covers all 5 customer test cases (TC1–TC5).

---

## Prerequisites

| Tool | Install |
|---|---|
| Java 11 | `brew install --cask temurin@11` |
| Maven | `brew install maven` |
| OrbStack | Already installed — open the app to start |
| WildFly 26 | See Step 3 below |

---

## Step 1 — Start SQL Server 2022

> Using SQL Server 2022 with `--platform linux/amd64` (x86 emulation via OrbStack).
> Azure SQL Edge is ARM-native but lacks sqlcmd. This image includes sqlcmd at `/opt/mssql-tools18/bin/`.

```bash
docker run -e 'ACCEPT_EULA=Y' -e 'MSSQL_SA_PASSWORD=EpmPoc123!' --platform linux/amd64 -p 1433:1433 --name sql1 --hostname sql1 -d mcr.microsoft.com/mssql/server:2022-latest
```

Verify it's running:
```bash
docker ps
# Should show sql1 container running on port 1433
```

---

## Step 2 — Create the Database

> Wait ~15 seconds after Step 1 before connecting — SQL Server needs time to initialise.

Connect using sqlcmd inside the container (`-C` trusts the self-signed certificate):

```bash
docker exec -it sql1 /opt/mssql-tools18/bin/sqlcmd -S localhost -U sa -P 'EpmPoc123!' -C
```

You should see a `1>` prompt. Then run:
```sql
CREATE DATABASE epm_poc;
GO
SELECT name FROM sys.databases WHERE name = 'epm_poc';
GO
EXIT
```

---

## Step 3 — Download and Start WildFly 26

```bash
# Download WildFly 26
curl -L -o /tmp/wildfly.zip \
  https://github.com/wildfly/wildfly/releases/download/26.1.3.Final/wildfly-26.1.3.Final.zip

# Extract to your home directory
unzip /tmp/wildfly.zip -d ~/

# Start WildFly
~/wildfly-26.1.3.Final/bin/standalone.sh
```

Wait for:
```
WildFly Full 26.1.3.Final (WildFly Core 18.1.2.Final) started in XXXXms
```

Verify: open http://localhost:9990 — WildFly management console should load.

> **Note:** Keep this terminal open. WildFly runs in the foreground.
> Open a new terminal tab for the next steps.

---

## Step 4 — Build the App

```bash
cd ~/Desktop/CodeTW/epm-app
mvn clean package
```

This produces: `target/epm-app.war`

---

## Step 5 — Deploy to WildFly

```bash
# Option A: Copy WAR directly (simplest)
cp target/epm-app.war ~/wildfly-26.1.3.Final/standalone/deployments/

# Option B: Use Maven plugin (WildFly must be running)
mvn wildfly:deploy
```

Watch the WildFly terminal for:
```
Deployed "epm-app.war" (runtime-name : "epm-app.war")
```

---

## Step 6 — Open the App

```
http://localhost:8080/epm-app/
```

You should see the EPM POC demo UI with the CRUD table and 6 demo buttons.

---

## Demo Endpoints Reference

| Endpoint | Test Case | What it does |
|---|---|---|
| `GET /api/users` | — | List all users |
| `POST /api/users` | — | Create user |
| `PUT /api/users/{id}` | — | Update user |
| `DELETE /api/users/{id}` | — | Delete user |
| `GET /api/users/slow` | **TC1** | WAITFOR DELAY 5s in SQL — slow query span |
| `GET /api/users/slow-app` | **TC2** | Thread.sleep(3s) at app layer — slow HTTP span |
| `GET /api/users/error` | **TC2** | Forces HTTP 500 — error rate demo |
| `POST /api/users` (any) | **TC3** | Full trace: HTTP → JAX-RS → JPA → SQL |
| `GET /api/users/stress` | **TC4** | Holds 15 connections for 10s |
| `GET /api/users/deadlock` | **TC5** | Java deadlock — blocked thread count spike |

---

## Useful Commands

```bash
# Rebuild and redeploy after code changes
mvn clean package && cp target/epm-app.war ~/wildfly-26.1.3.Final/standalone/deployments/

# Undeploy
rm ~/wildfly-26.1.3.Final/standalone/deployments/epm-app.war

# Stop WildFly
# Ctrl+C in the WildFly terminal

# Restart SQL Server
docker restart sql1

# Check SQL Server logs
docker logs sql1

# Stop and remove SQL Server
docker stop sql1 && docker rm sql1
```

---

## Project Structure

```
epm-app/
├── pom.xml                          Maven build file
├── README.md                        This file
└── src/main/
    ├── java/com/truewatch/epm/
    │   ├── app/
    │   │   ├── JaxRsApplication.java     Registers /api path
    │   │   └── EntityManagerProducer.java CDI producer for EntityManager
    │   ├── entity/
    │   │   └── User.java                  JPA entity (users table)
    │   ├── repository/
    │   │   └── UserRepository.java        CRUD data access
    │   └── resource/
    │       └── UserResource.java          REST endpoints + TC1-TC5 demo triggers
    ├── resources/META-INF/
    │   └── persistence.xml           DB connection config (change for Windows)
    └── webapp/
        ├── WEB-INF/
        │   ├── beans.xml             Enables CDI
        │   └── jboss-deployment-structure.xml  WildFly classloader config
        └── index.html                Browser UI
```

---

## Moving to EC2 Windows

The only change needed is in `persistence.xml` — update the JDBC URL to point to
the local SQL Server instance on Windows:

```xml
<!-- No change needed if you followed the Windows setup guide defaults -->
<property name="javax.persistence.jdbc.url"
          value="jdbc:sqlserver://localhost:1433;databaseName=epm_poc;encrypt=false;trustServerCertificate=true"/>
<property name="javax.persistence.jdbc.user" value="sa"/>
<property name="javax.persistence.jdbc.password" value="EpmPoc123!"/>
```

Then run `mvn clean package` on your Mac and copy `target/epm-app.war` to the EC2 instance.

---

## TC5 Warning

The `/api/users/deadlock` endpoint creates two permanently deadlocked threads.
They are daemon threads (won't prevent JVM shutdown) but will persist until
WildFly is restarted. **Run this endpoint only once per session.**

To clear: `Ctrl+C` in the WildFly terminal, then restart with `standalone.sh`.
