package com.truewatch.epm.app;

/**
 * No longer needed.
 *
 * EntityManager is now injected via @PersistenceContext in UserRepository.
 * WildFly's JTA container manages the EntityManagerFactory and transaction
 * boundaries via the EPMDataSource defined in standalone.xml.
 */
public class EntityManagerProducer {
    // intentionally empty
}
