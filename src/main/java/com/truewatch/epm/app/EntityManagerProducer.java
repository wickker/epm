package com.truewatch.epm.app;

import javax.annotation.PostConstruct;
import javax.annotation.PreDestroy;
import javax.enterprise.context.ApplicationScoped;
import javax.enterprise.context.RequestScoped;
import javax.enterprise.inject.Disposes;
import javax.enterprise.inject.Produces;
import javax.persistence.EntityManager;
import javax.persistence.EntityManagerFactory;
import javax.persistence.Persistence;

/**
 * CDI producer for EntityManager.
 *
 * Creates one EntityManagerFactory for the app lifetime (ApplicationScoped),
 * and produces a new EntityManager per HTTP request (RequestScoped).
 *
 * Using RESOURCE_LOCAL (not JTA) so transactions are managed manually
 * in the repository layer.
 */
@ApplicationScoped
public class EntityManagerProducer {

    private EntityManagerFactory emf;

    @PostConstruct
    public void init() {
        // "epmPU" matches the persistence-unit name in persistence.xml
        emf = Persistence.createEntityManagerFactory("epmPU");
    }

    @Produces
    @RequestScoped
    public EntityManager produce() {
        return emf.createEntityManager();
    }

    public void close(@Disposes EntityManager em) {
        if (em.isOpen()) {
            em.close();
        }
    }

    @PreDestroy
    public void destroy() {
        if (emf != null && emf.isOpen()) {
            emf.close();
        }
    }
}
