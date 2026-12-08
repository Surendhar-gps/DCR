package com.brainora.brainora.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import com.brainora.brainora.entity.GroupBannerData;

public interface GroupBannerRepository extends JpaRepository<GroupBannerData, Long> {
}
