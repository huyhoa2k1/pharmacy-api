package com.howie.pharmacy.pharmacy_store.dto.category;

import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class CategoryTreeDto {
    private Integer id;
    private String name;
    private String slug;
    private String imageUrl;
    private List<CategoryTreeDto> children;
}
