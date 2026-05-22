package com.truewatch.epm.repository;

import com.truewatch.epm.entity.User;

import javax.enterprise.context.RequestScoped;
import javax.persistence.EntityManager;
import javax.persistence.PersistenceContext;
import javax.transaction.Transactional;
import java.util.List;

@RequestScoped
public class UserRepository {

    // Container-managed EntityManager — WildFly handles the lifecycle,
    // transaction enlistment, and connection pool (Agroal) under the hood.
    @PersistenceContext(unitName = "epmPU")
    private EntityManager em;

    public List<User> findAll() {
        return em.createQuery("SELECT u FROM User u ORDER BY u.createdAt DESC", User.class)
                .getResultList();
    }

    public User findById(Long id) {
        return em.find(User.class, id);
    }

    @Transactional
    public User save(User user) {
        em.persist(user);
        return user;
    }

    @Transactional
    public User update(Long id, User updated) {
        User existing = em.find(User.class, id);
        if (existing == null) return null;
        existing.setName(updated.getName());
        existing.setEmail(updated.getEmail());
        existing.setDepartment(updated.getDepartment());
        // Entity is managed — changes flush automatically on tx commit
        return existing;
    }

    @Transactional
    public boolean delete(Long id) {
        User user = em.find(User.class, id);
        if (user == null) return false;
        em.remove(user);
        return true;
    }
}
