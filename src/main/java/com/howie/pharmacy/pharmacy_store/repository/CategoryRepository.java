package com.howie.pharmacy.pharmacy_store.repository;

import java.util.List;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import com.howie.pharmacy.pharmacy_store.entity.Category;

@Repository
public interface CategoryRepository extends JpaRepository<Category, Integer>, JpaSpecificationExecutor<Category> {
    Category findBySlug(String slug);

    boolean existsByName(String name);

    boolean existsByParentId(Integer parentId);

    @EntityGraph(attributePaths = "children")
    List<Category> findByParentIsNullOrderByIdAsc();
}
