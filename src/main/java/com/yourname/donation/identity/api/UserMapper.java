package com.yourname.donation.identity.api;

import com.yourname.donation.identity.domain.Role;
import com.yourname.donation.identity.domain.User;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.List;
import java.util.Set;

@Mapper(componentModel = "spring")
public interface UserMapper {

    @Mapping(target = "emailVerified", expression = "java(user.isEmailVerified())")
    @Mapping(target = "status", expression = "java(user.getStatus().name())")
    UserResponse toResponse(User user);

    @Mapping(target = "emailVerified", expression = "java(user.isEmailVerified())")
    @Mapping(target = "status", expression = "java(user.getStatus().name())")
    AdminUserResponse toAdminResponse(User user);

    default List<String> roleNames(Set<Role> roles) {
        return roles.stream().map(role -> role.getName().name()).sorted().toList();
    }
}
