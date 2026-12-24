package com.softmax.convo.service;

import com.softmax.convo.model.User;
import com.softmax.convo.repository.UserRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
public class UserService {

    private final UserRepository userRepository;

    public UserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    public Optional<User> findByEmail(String email) {
        return userRepository.findByEmailIgnoreCase(email);
    }
    public boolean existsByEmail(String email){
        return userRepository.existsByEmailIgnoreCase(email);
    }




    public Optional<User> findByUsername(String username) {
        return userRepository.findByUsername(username);
    }

    public User save(User user) {
        return userRepository.save(user);
    }

    // ===================== 🔥 SEARCH FEATURE =====================
    // Search by username OR fullName (keyword based)
    public List<User> searchUsers(String keyword) {

        if (keyword == null || keyword.trim().isEmpty()) {
            return List.of();
        }

        String k = keyword.trim();

        return userRepository
                .findByUsernameContainingIgnoreCaseOrFullNameContainingIgnoreCase(k, k);
    }
}






//package com.softmax.convo.service;
//
//import com.softmax.convo.model.User;
//import com.softmax.convo.repository.UserRepository;
//import org.springframework.stereotype.Service;
//
//import java.util.Optional;
//
//@Service
//public class UserService {
//
//    private final UserRepository userRepository;
//
//    public UserService(UserRepository userRepository) {
//        this.userRepository = userRepository;
//    }
//
////    public Optional<User> findByEmail(String email) {
////        return userRepository.findByEmail(email);
////    }
//    public Optional<User> findByEmail(String email) {
//        return userRepository.findByEmailIgnoreCase(email);
//    }
//
//    public Optional<User> findByUsername(String username) {
//        return userRepository.findByUsername(username);
//    }
//
//    public User save(User user) {
//        return userRepository.save(user);
//    }
//}
