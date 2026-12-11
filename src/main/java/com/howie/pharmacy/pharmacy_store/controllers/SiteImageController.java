package com.howie.pharmacy.pharmacy_store.controllers;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.howie.pharmacy.pharmacy_store.entity.SiteImage;
import com.howie.pharmacy.pharmacy_store.repository.SiteImageRepository;

@RestController
@RequestMapping("/api/site-images")
public class SiteImageController {

    // slot -> max number of images
    private static final Map<String, Integer> SLOT_LIMITS = Map.of(
            "HERO_BACKGROUND", 1,
            "HERO_SLIDES", 12,
            "FLASH_SALE_BANNER", 1,
            "BEST_SELLER_BANNER", 1);

    private static final Set<String> ALLOWED_SCHEMES = Set.of("https://", "http://");

    private final SiteImageRepository repository;

    public SiteImageController(SiteImageRepository repository) {
        this.repository = repository;
    }

    @GetMapping
    public Map<String, List<String>> getAll() {
        Map<String, List<String>> result = new LinkedHashMap<>();
        SLOT_LIMITS.keySet().forEach(slot -> result.put(slot, new java.util.ArrayList<>()));
        for (SiteImage image : repository.findAllByOrderBySlotAscSortOrderAsc()) {
            List<String> urls = result.get(image.getSlot());
            if (urls != null) {
                urls.add(image.getImageUrl());
            }
        }
        return result;
    }

    @PutMapping("/{slot}")
    @Transactional
    public List<String> replace(@PathVariable String slot, @RequestBody List<String> urls) {
        Integer limit = SLOT_LIMITS.get(slot);
        if (limit == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown slot: " + slot);
        }
        if (urls.size() > limit) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Too many images for slot " + slot);
        }
        for (String url : urls) {
            if (url == null || ALLOWED_SCHEMES.stream().noneMatch(url::startsWith)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid image url");
            }
        }

        repository.deleteBySlot(slot);
        repository.flush();
        for (int i = 0; i < urls.size(); i++) {
            SiteImage image = new SiteImage();
            image.setSlot(slot);
            image.setSortOrder(i);
            image.setImageUrl(urls.get(i));
            repository.save(image);
        }
        return urls;
    }
}
