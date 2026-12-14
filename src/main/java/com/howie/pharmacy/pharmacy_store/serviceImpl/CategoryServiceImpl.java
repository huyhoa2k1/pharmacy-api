package com.howie.pharmacy.pharmacy_store.serviceImpl;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import com.howie.pharmacy.pharmacy_store.dto.common.ListRequest;
import com.howie.pharmacy.pharmacy_store.dto.common.PagerRequest.FilterOp;

import com.howie.pharmacy.pharmacy_store.dto.category.CategoryDto;
import com.howie.pharmacy.pharmacy_store.dto.category.CategoryResponseDto;
import com.howie.pharmacy.pharmacy_store.dto.category.CategoryTreeDto;
import com.howie.pharmacy.pharmacy_store.dto.category.CategoryCreateDto;
import com.howie.pharmacy.pharmacy_store.entity.Category;
import com.howie.pharmacy.pharmacy_store.exception.AppExceptions.BadRequestException;
import com.howie.pharmacy.pharmacy_store.mapper.CategoryMapper;
import com.howie.pharmacy.pharmacy_store.repository.CategoryRepository;
import com.howie.pharmacy.pharmacy_store.repository.ProductRepository;
import com.howie.pharmacy.pharmacy_store.services.CategoryService;
import com.howie.pharmacy.pharmacy_store.services.ProductVectorIndexService;
import com.howie.pharmacy.pharmacy_store.utils.SpecificationBuilder;
import com.howie.pharmacy.pharmacy_store.utils.SpecificationBuilder.Field;

import jakarta.transaction.Transactional;

@Service
public class CategoryServiceImpl implements CategoryService {
    private final CategoryRepository categoryRepository;
    private final CategoryMapper categoryMapper;
    private final ProductRepository productRepository;
    private final ProductVectorIndexService productVectorIndexService;

    public CategoryServiceImpl(CategoryRepository categoryRepository, CategoryMapper categoryMapper,
            ProductRepository productRepository, ProductVectorIndexService productVectorIndexService) {
        this.categoryRepository = categoryRepository;
        this.categoryMapper = categoryMapper;
        this.productRepository = productRepository;
        this.productVectorIndexService = productVectorIndexService;
    }

    private static final Map<String, Field> CATEGORY_FIELDS = Map.of(
            "id", Field.of("id"),
            "name", Field.of("name"),
            "slug", Field.of("slug"),
            "parentId", Field.of("parent.id"),
            "createdAt", Field.of("createdAt", FilterOp.BETWEEN));

    @Override
    @Transactional
    public Page<CategoryResponseDto> getAllCategories(ListRequest request) {
        return SpecificationBuilder.page(categoryRepository, request.getPager(), CATEGORY_FIELDS,
                Sort.by(Sort.Direction.ASC, "id"), null).map(categoryMapper::toResponseDto);
    }

    @Override
    @Transactional
    public List<CategoryTreeDto> getTree() {
        return categoryRepository.findByParentIsNullOrderByIdAsc().stream()
                .map(root -> {
                    List<CategoryTreeDto> children = root.getChildren() == null ? List.of()
                            : root.getChildren().stream().map(c -> toTreeDto(c, List.of())).toList();
                    return toTreeDto(root, children);
                })
                .toList();
    }

    private CategoryTreeDto toTreeDto(Category c, List<CategoryTreeDto> children) {
        return new CategoryTreeDto(c.getId(), c.getName(), c.getSlug(), c.getImageUrl(), children);
    }

    // parentId: null = leave as is, <= 0 = detach to root, otherwise attach under
    // that root category.
    private void applyParent(Category category, Integer parentId) {
        if (parentId == null) {
            return;
        }
        if (parentId <= 0) {
            category.setParent(null);
            return;
        }
        if (parentId.equals(category.getId())) {
            throw new BadRequestException("A category cannot be its own parent");
        }
        Category parent = categoryRepository.findById(parentId)
                .orElseThrow(() -> new BadRequestException("Parent category not found"));
        if (parent.getParent() != null) {
            throw new BadRequestException("Parent must be a top-level category");
        }
        if (category.getId() != null && categoryRepository.existsByParentId(category.getId())) {
            throw new BadRequestException("A category that has children cannot become a child");
        }
        category.setParent(parent);
    }

    @Override
    @Transactional
    public Optional<CategoryResponseDto> create(CategoryCreateDto categoryCreateDto) {
        if (categoryRepository.existsByName(categoryCreateDto.getName())) {
            throw new IllegalArgumentException("Category with this name already exists");
        }

        Category category = categoryMapper.toEntity(categoryCreateDto);
        applyParent(category, categoryCreateDto.getParentId());
        if (category.getImageUrl() != null && category.getImageUrl().isBlank()) {
            category.setImageUrl(null);
        }
        category.setCreatedAt(java.time.LocalDateTime.now());
        category.setUpdatedAt(java.time.LocalDateTime.now());

        return Optional.of(categoryMapper.toResponseDto(categoryRepository.save(category)));
    }

    @Override
    @Transactional
    public Optional<CategoryResponseDto> update(Integer id, CategoryCreateDto categoryCreateDto) {
        Category existingCategory = categoryRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Category not found"));

        if (categoryRepository.existsByName(categoryCreateDto.getName())
                && !existingCategory.getName().equals(categoryCreateDto.getName())) {
            throw new IllegalArgumentException("Category with this name already exists");
        }

        categoryMapper.updateEntityFromDto(categoryCreateDto, existingCategory);
        applyParent(existingCategory, categoryCreateDto.getParentId());
        // Blank imageUrl is the client's signal to clear the image; null keeps the
        // current one.
        if (categoryCreateDto.getImageUrl() != null && categoryCreateDto.getImageUrl().isBlank()) {
            existingCategory.setImageUrl(null);
        }
        existingCategory.setUpdatedAt(java.time.LocalDateTime.now());

        Category savedCategory = categoryRepository.save(existingCategory);
        productRepository.findIdsByCategoryId(savedCategory.getId()).forEach(productVectorIndexService::enqueue);
        return Optional.of(categoryMapper.toResponseDto(savedCategory));
    }

    @Override
    @Transactional
    public void delete(Integer id) {
        if (!categoryRepository.existsById(id)) {
            throw new IllegalArgumentException("Category not found");
        }
        if (categoryRepository.existsByParentId(id)) {
            throw new BadRequestException("Cannot delete a category that still has child categories");
        }
        productRepository.findIdsByCategoryId(id).forEach(productVectorIndexService::enqueue);
        categoryRepository.deleteById(id);
    }

    @Override
    @Transactional
    public Optional<CategoryDto> findById(Integer id) {
        return categoryRepository.findById(id)
                .map(categoryMapper::toDto);
    }
}
