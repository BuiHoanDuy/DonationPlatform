package com.yourname.donation.identity.infrastructure;

import com.yourname.donation.identity.domain.Role;
import com.yourname.donation.identity.RoleName;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface RoleRepository extends JpaRepository<Role, Long> {

    Optional<Role> findByName(RoleName name);
}
