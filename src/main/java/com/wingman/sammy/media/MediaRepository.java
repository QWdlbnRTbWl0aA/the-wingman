package com.wingman.sammy.media;

import com.wingman.sammy.dto.SavedMedia;
import com.wingman.sammy.dto.StoreDtoMedia;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.namedparam.BeanPropertySqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Repository
public class MediaRepository {
    private final NamedParameterJdbcTemplate namedJdbc;
    private final String insertMediaStr;

    public MediaRepository(NamedParameterJdbcTemplate namedJdbc,
                           @Value("classpath:db/sql/insert_downloaded_media.sql") Resource sql) throws IOException {
        this.namedJdbc = namedJdbc;
        this.insertMediaStr = sql.getContentAsString(StandardCharsets.UTF_8);
    }

    @Transactional
    public SavedMedia insertMediaData(StoreDtoMedia storeDtoMedia) {
        GeneratedKeyHolder key = new GeneratedKeyHolder();
        BeanPropertySqlParameterSource params = new BeanPropertySqlParameterSource(storeDtoMedia);
        namedJdbc.update(insertMediaStr, params, key, new String[]{"id"});
        Number keyValue = key.getKey();
        if (keyValue == null) {
            throw new IllegalStateException("Failed to retrieve generated media id");
        }
        return new SavedMedia(
                keyValue.longValue(),
                storeDtoMedia.path(),
                storeDtoMedia.fileName(),
                storeDtoMedia.mimeType()
        );
    }
}
