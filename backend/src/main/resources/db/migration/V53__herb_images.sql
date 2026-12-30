CREATE TABLE herb_images (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    photo MEDIUMBLOB NOT NULL,
    thumbnail MEDIUMBLOB NOT NULL
);

CREATE TABLE herb_revision_images (
    revision_id BIGINT NOT NULL,
    position_no INT NOT NULL,
    image_id BIGINT NOT NULL,
    PRIMARY KEY (revision_id, position_no),
    UNIQUE (revision_id, image_id),
    FOREIGN KEY (revision_id) REFERENCES content_revisions(id),
    FOREIGN KEY (image_id) REFERENCES herb_images(id),
    CHECK (position_no BETWEEN 1 AND 8)
);
