package com.truewatch.epm.app;

import javax.ws.rs.ApplicationPath;
import javax.ws.rs.core.Application;

// All REST endpoints are served under /api/*
// e.g. GET http://localhost:8080/epm-app/api/users
@ApplicationPath("/api")
public class JaxRsApplication extends Application {
}
