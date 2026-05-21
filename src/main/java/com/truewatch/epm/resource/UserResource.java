package com.truewatch.epm.resource;

import com.truewatch.epm.entity.User;
import com.truewatch.epm.repository.UserRepository;

import javax.enterprise.context.RequestScoped;
import javax.inject.Inject;
import javax.ws.rs.*;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Path("/users")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
@RequestScoped
public class UserResource {

    // -----------------------------------------------------------------------
    // DB connection details for demo endpoints (direct JDBC)
    // On Mac:    points to Azure SQL Edge in Docker
    // On Windows: change to your SQL Server instance (same defaults if you
    //             followed the setup guide)
    // -----------------------------------------------------------------------
    private static final String JDBC_URL =
            "jdbc:sqlserver://localhost:1433;databaseName=epm_poc;encrypt=false;trustServerCertificate=true";
    private static final String JDBC_USER = "sa";
    private static final String JDBC_PASS = "EpmPoc123!";

    @Inject
    private UserRepository repository;

    // =======================================================================
    // CRUD
    // =======================================================================

    @GET
    public Response getAll() {
        return Response.ok(repository.findAll()).build();
    }

    @GET
    @Path("/{id}")
    public Response getById(@PathParam("id") Long id) {
        User user = repository.findById(id);
        if (user == null) {
            return Response.status(Response.Status.NOT_FOUND)
                    .entity(map("error", "User not found: " + id))
                    .build();
        }
        return Response.ok(user).build();
    }

    @POST
    public Response create(User user) {
        User saved = repository.save(user);
        return Response.status(Response.Status.CREATED).entity(saved).build();
    }

    @PUT
    @Path("/{id}")
    public Response update(@PathParam("id") Long id, User user) {
        User updated = repository.update(id, user);
        if (updated == null) {
            return Response.status(Response.Status.NOT_FOUND)
                    .entity(map("error", "User not found: " + id))
                    .build();
        }
        return Response.ok(updated).build();
    }

    @DELETE
    @Path("/{id}")
    public Response delete(@PathParam("id") Long id) {
        boolean deleted = repository.delete(id);
        if (!deleted) {
            return Response.status(Response.Status.NOT_FOUND)
                    .entity(map("error", "User not found: " + id))
                    .build();
        }
        return Response.noContent().build();
    }

    // =======================================================================
    // TC1 — Long-running query (SQL-layer delay)
    // DDTrace instruments the JDBC Statement.execute() call.
    // The span will show: db.statement=WAITFOR DELAY, duration ~5000ms
    // =======================================================================

    @GET
    @Path("/slow")
    public Response slowQuery() {
        long start = System.currentTimeMillis();
        try (Connection conn = DriverManager.getConnection(JDBC_URL, JDBC_USER, JDBC_PASS);
             Statement stmt = conn.createStatement()) {
            // Simulate a slow query — WAITFOR DELAY is SQL Server's sleep equivalent
            // DDTrace will capture this as a db span with the 5s duration
            stmt.execute("WAITFOR DELAY '00:00:05'");
        } catch (Exception e) {
            return Response.serverError().entity(map("error", e.getMessage())).build();
        }
        long duration = System.currentTimeMillis() - start;
        return Response.ok(map("message", "Slow query completed", "duration_ms", duration)).build();
    }

    // =======================================================================
    // TC2 — App-layer slowness (not DB)
    // Thread.sleep at the JAX-RS layer — shows in APM P95 latency as a slow
    // HTTP span, with no corresponding slow DB span (distinguishes app vs DB).
    // =======================================================================

    @GET
    @Path("/slow-app")
    public Response slowApp() {
        long start = System.currentTimeMillis();
        try {
            Thread.sleep(3000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        long duration = System.currentTimeMillis() - start;
        return Response.ok(map("message", "App-layer slow response", "duration_ms", duration)).build();
    }

    // =======================================================================
    // TC2 — Forced error
    // Throws a RuntimeException — DDTrace captures this as an error span.
    // Shows up in TrueWatch APM error rate dashboard.
    // =======================================================================

    @GET
    @Path("/error")
    public Response forcedError() {
        throw new RuntimeException("Simulated application error — TrueWatch EPM POC demo");
    }

    // =======================================================================
    // TC4 — Connection pool stress
    // Opens 15 direct JDBC connections and holds them for 10 seconds.
    // On Windows with Agroal datasource, this exhausts the pool and triggers
    // WaitCount > 0 in JMX metrics collected by DataKit.
    // =======================================================================

    @GET
    @Path("/stress")
    public Response stressPool() {
        List<Connection> connections = new ArrayList<>();
        try {
            // Open 15 connections simultaneously
            for (int i = 0; i < 15; i++) {
                connections.add(DriverManager.getConnection(JDBC_URL, JDBC_USER, JDBC_PASS));
            }
            // Hold them open — other requests queuing during this window shows pool exhaustion
            Thread.sleep(10000);
            return Response.ok(map(
                    "message", "Pool stress completed",
                    "connections_held", 15,
                    "hold_duration_ms", 10000
            )).build();
        } catch (Exception e) {
            return Response.serverError().entity(map("error", e.getMessage())).build();
        } finally {
            for (Connection conn : connections) {
                try { conn.close(); } catch (Exception ignored) {}
            }
        }
    }

    // =======================================================================
    // TC5 — Thread deadlock
    // Spawns two threads that acquire locks in reverse order — classic Java
    // deadlock. The threads never complete and remain in BLOCKED state.
    //
    // WARNING: Deadlocked threads persist until WildFly is restarted.
    // Run this endpoint only once per session. To clear: restart WildFly.
    //
    // TrueWatch detection: jvm_threads.BlockedThreadCount rises → alert fires
    // → webhook calls jstack → thread dump is logged back into TrueWatch.
    // =======================================================================

    private static final Object LOCK_A = new Object();
    private static final Object LOCK_B = new Object();

    @GET
    @Path("/deadlock")
    public Response triggerDeadlock() {
        Thread t1 = new Thread(() -> {
            synchronized (LOCK_A) {
                try { Thread.sleep(100); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                // Waits for LOCK_B — which t2 is holding
                synchronized (LOCK_B) { /* never reached */ }
            }
        }, "epm-deadlock-thread-1");

        Thread t2 = new Thread(() -> {
            synchronized (LOCK_B) {
                try { Thread.sleep(100); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                // Waits for LOCK_A — which t1 is holding
                synchronized (LOCK_A) { /* never reached */ }
            }
        }, "epm-deadlock-thread-2");

        t1.setDaemon(true); // daemon so they don't prevent JVM shutdown
        t2.setDaemon(true);
        t1.start();
        t2.start();

        try {
            // Give threads time to acquire their first locks and deadlock
            Thread.sleep(500);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        return Response.ok(map(
                "message", "Deadlock triggered — monitor jvm_threads.BlockedThreadCount in TrueWatch",
                "thread_1", t1.getName(),
                "thread_2", t2.getName(),
                "note", "Threads are daemon threads — restart WildFly to clear"
        )).build();
    }

    // =======================================================================
    // Helper — builds a Map for JSON responses without importing Jackson
    // =======================================================================

    private Map<String, Object> map(Object... keysAndValues) {
        Map<String, Object> m = new HashMap<>();
        for (int i = 0; i < keysAndValues.length - 1; i += 2) {
            m.put(String.valueOf(keysAndValues[i]), keysAndValues[i + 1]);
        }
        return m;
    }
}
