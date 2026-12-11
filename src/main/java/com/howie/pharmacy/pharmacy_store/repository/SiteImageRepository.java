package com.howie.pharmacy.pharmacy_store.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.howie.pharmacy.pharmacy_store.entity.SiteImage;

public interface SiteImageRepository extends JpaRepository<SiteImage, Long> {

    List<SiteImage> findAllByOrderBySlotAscSortOrderAsc();

    void deleteBySlot(String slot);
}
