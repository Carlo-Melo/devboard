package com.devboard.repository;

import com.devboard.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, Long> {

    boolean existsByUsername(String username);

    boolean existsByEmail(String email);

    @Query("select (count(u) > 0) from User u where u.authProvider = com.devboard.entity.enums.AuthProvider.TRADITIONAL and lower(trim(u.email)) = lower(trim(:email))")
    boolean existsByEmailIgnoreCase(@Param("email") String email);

    Optional<User> findByEmail(String email);

    @Query("select u from User u where u.authProvider = com.devboard.entity.enums.AuthProvider.TRADITIONAL and lower(trim(u.email)) = lower(trim(:email))")
    Optional<User> findByNormalizedEmail(@Param("email") String email);

    @Query("select u from User u where u.authProvider = :provider and lower(trim(u.email)) = lower(trim(:email))")
    Optional<User> findByNormalizedEmailAndProvider(@Param("email") String email, @Param("provider") com.devboard.entity.enums.AuthProvider provider);

    @Query("select u from User u where lower(trim(u.email)) = lower(trim(:email))")
    java.util.List<User> findAccountsByNormalizedEmail(@Param("email") String email);

    Optional<User> findByUsername(String username);

    Optional<User> findByGithubId(Long githubId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.githubId = :githubId")
    Optional<User> findLockedByGithubId(@Param("githubId") Long githubId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.githubHistoricalId = :githubId and u.authProvider = com.devboard.entity.enums.AuthProvider.GITHUB")
    Optional<User> findHistoricalGithubAccount(@Param("githubId") Long githubId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.id = :id")
    Optional<User> findLockedById(@Param("id") Long id);

    @Query(value = "select lower(btrim(:first)) = lower(btrim(:second))", nativeQuery = true)
    boolean sameEmail(@Param("first") String first, @Param("second") String second);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.authProvider = com.devboard.entity.enums.AuthProvider.TRADITIONAL and lower(trim(u.email)) = lower(trim(:email))")
    Optional<User> findByEmailForVerification(@Param("email") String email);
}
