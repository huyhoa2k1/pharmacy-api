CREATE TABLE site_images (
    id BIGSERIAL PRIMARY KEY,
    slot VARCHAR(50) NOT NULL,
    sort_order INTEGER NOT NULL DEFAULT 0,
    image_url TEXT NOT NULL
);

CREATE INDEX idx_site_images_slot ON site_images (slot, sort_order);

INSERT INTO site_images (slot, sort_order, image_url) VALUES
('HERO_BACKGROUND', 0, 'https://prod-cdn.pharmacity.io/e-com/images/banners/20260731041315-0-imaget8.png?versionId=uX2n4Zbnx9m_oAMvbi3qjabhH8op4PJX'),
('HERO_SLIDES', 0, 'https://production-cdn.pharmacity.io/digital/1590x0/plain/e-com/images/banners/20260131173232-0-hen.png?versionId=NH2BO4kn.nEaKeq4MxOqa2xoqdyuubR7'),
('HERO_SLIDES', 1, 'https://production-cdn.pharmacity.io/digital/1590x0/plain/e-com/images/banners/20260723075253-0-592_254-hero.jpg?versionId=esUJ2VFBPscRAM5QUe4ggCPiFuklQmEX'),
('HERO_SLIDES', 2, 'https://production-cdn.pharmacity.io/digital/1590x0/plain/e-com/images/banners/20260813093633-0-1184x508.png?versionId=wo2fTjTd7696vv8jyJyXbAjILbyc8wIQ'),
('HERO_SLIDES', 3, 'https://production-cdn.pharmacity.io/digital/1590x0/plain/e-com/images/banners/20260818085806-0-Bw.png?versionId=FbNAOyazW.1EQtZij7SBLz6wEApRj_hZ'),
('FLASH_SALE_BANNER', 0, 'https://prod-cdn.pharmacity.io/e-com/images/flashsale/20260805020324-0-Home_Flashsale_web.png?versionId=qcHQ6.0JKKgkZNotOyzH659ni7BfmvOf');
