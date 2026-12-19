package com.backend.application.service.impl;

import com.backend.application.adapter.repository.BookRepository;

import com.backend.application.adapter.repository.CategoryRepository;
import com.backend.application.dto.request.category.CategoryRequest;
import com.backend.application.dto.response.PageResponse;
import com.backend.application.dto.response.category.CategoryResponse;
import com.backend.application.mapper.ResponseMapper;
import com.backend.application.service.CategoryService;
import com.backend.domain.exception.BusinessException;
import com.backend.domain.model.Category;
import com.backend.domain.valueobject.BestsellerPeriod;
import com.backend.domain.valueobject.BusinessError;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
public class CategoryServiceImpl implements CategoryService {

    private final CategoryRepository categoryRepository;
    private final BookRepository bookRepository;
    private final ResponseMapper responseMapper;

    @Override
    public List<CategoryResponse> getCategories() {
        return categoryRepository.findAll().stream().map(responseMapper::toCategoryResponse).toList();
    }

    /** Admin: tìm thể loại theo từ khóa, có phân trang. */
    @Override
    public PageResponse<CategoryResponse> searchCategories(String keyword, int page, int size) {
        return responseMapper.toPageResponse(
                categoryRepository.search(keyword, page, size), responseMapper::toCategoryResponse);
    }

    /** Admin tạo thể loại; tên thể loại không được trùng. */
    @Override
    @Transactional
    public CategoryResponse createCategory(CategoryRequest req) {
        if (categoryRepository.existsByName(req.getName(), null)) {
            throw new BusinessException(BusinessError.CATEGORY_EXISTED);
        }
        Category category = new Category();
        applyRequest(category, req);
        return responseMapper.toCategoryResponse(categoryRepository.save(category));
    }

    /** Admin sửa thể loại; tên mới không được trùng với thể loại khác (bỏ qua chính nó). */
    @Override
    @Transactional
    public CategoryResponse updateCategory(Long categoryId, CategoryRequest req) {
        Category category = categoryRepository.findById(categoryId)
                .orElseThrow(() -> new BusinessException(BusinessError.CATEGORY_NOT_FOUND));
        if (categoryRepository.existsByName(req.getName(), categoryId)) {
            throw new BusinessException(BusinessError.CATEGORY_EXISTED);
        }
        applyRequest(category, req);
        return responseMapper.toCategoryResponse(categoryRepository.update(category));
    }

    /** Admin xóa thể loại; không cho xóa khi thể loại còn gắn với sách nào. */
    @Override
    @Transactional
    public void deleteCategory(Long categoryId) {
        categoryRepository.findById(categoryId)
                .orElseThrow(() -> new BusinessException(BusinessError.CATEGORY_NOT_FOUND));
        if (bookRepository.existsByCategoryId(categoryId)) {
            throw new BusinessException(BusinessError.CATEGORY_IN_USE);
        }
        categoryRepository.deleteById(categoryId);
    }

    private void applyRequest(Category category, CategoryRequest req) {
        category.setName(req.getName().trim());
        String description = req.getDescription();
        category.setDescription(description == null || description.isBlank() ? null : description.trim());
    }

    /** Admin (dashboard): thể loại bán chạy nhất trong kỳ. */
    @Override
    @Transactional(readOnly = true)
    public List<CategoryResponse> getBestsellers(BestsellerPeriod period) {
        return categoryRepository.findBestsellers(period.endingAt(Instant.now()))
                .stream().map(responseMapper::toCategoryResponse).toList();
    }
}
