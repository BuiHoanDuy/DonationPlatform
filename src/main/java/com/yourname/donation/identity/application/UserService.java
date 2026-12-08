package com.yourname.donation.identity.application;

import com.yourname.donation.identity.domain.User;
import com.yourname.donation.identity.infrastructure.UserRepository;
import com.yourname.donation.shared.exception.BusinessException;
import com.yourname.donation.shared.exception.ErrorCode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    private final UserRepository users;

    public UserService(UserRepository users) {
        this.users = users;
    }

    @Transactional(readOnly = true)
    public User getById(long userId) {
        return users.findById(userId).filter(user -> !user.isDeleted())
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    /** ID-06: chỉ đổi tên và số điện thoại. */
    @Transactional
    public User updateProfile(long userId, String fullName, String phone) {
        User user = getById(userId);
        user.updateProfile(fullName.trim(), phone == null || phone.isBlank() ? null : phone.trim());
        return user;
    }
}
