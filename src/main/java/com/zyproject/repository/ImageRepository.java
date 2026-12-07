package com.zyproject.repository;

import com.zyproject.domain.Image;

import java.util.Optional;

public interface ImageRepository {
    /** Keeps the picture and returns it with the number it is asked by from then on. */
    Image save(Image image);

    Optional<Image> findById(long id);
}
