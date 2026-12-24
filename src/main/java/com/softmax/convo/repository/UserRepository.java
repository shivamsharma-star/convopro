package com.softmax.convo.repository;

import com.softmax.convo.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {

    // 🔑 Firebase login primary lookup
    Optional<User> findByEmailIgnoreCase(String email);

    // Username availability
    Optional<User> findByUsername(String username);

    // If you are using UUID as public id
    Optional<User> findByUserUuid(String userUuid);

    // ⚡ Fast checks (recommended)
    boolean existsByEmailIgnoreCase(String email);

    boolean existsByUsername(String username);

    Optional<User> findByEmail(String email);

    // ===================== 🔥 SEARCH FEATURE =====================
    // Search by username OR fullName (case-insensitive)
    List<User> findByUsernameContainingIgnoreCaseOrFullNameContainingIgnoreCase(
            String username,
            String fullName
    );
}





//package com.softmax.convo.repository;
//
//import com.softmax.convo.model.User;
//import org.springframework.data.jpa.repository.JpaRepository;
//import org.springframework.stereotype.Repository;
//
//import java.util.Optional;
//
//@Repository
//public interface UserRepository extends JpaRepository<User, Long> {
//
//    // 🔑 Firebase login primary lookup
//    Optional<User> findByEmailIgnoreCase(String email);
//
//    // Username availability
//    Optional<User> findByUsername(String username);
//
//    // If you are using UUID as public id
//    Optional<User> findByUserUuid(String userUuid);
//
//    // ⚡ Fast checks (recommended)
//    boolean existsByEmailIgnoreCase(String email);
//
//    boolean existsByUsername(String username);
//
//    Optional<User> findByEmail(String email);
//}
//
//
//
//
//
////package com.softmax.convo.repository;
////
////import com.softmax.convo.model.User;
////import org.springframework.data.jpa.repository.JpaRepository;
////
////import java.util.Optional;
////
////public interface UserRepository extends JpaRepository<User, Long> {
////
////    Optional<User> findByEmail(String email);
////
////    Optional<User> findByUsername(String username);
////
////    Optional<User> findByUserUuid(String userUuid);
////}
