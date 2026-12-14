package com.edublitz.userservice.config;

import com.edublitz.userservice.model.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

/**
 * One-time, idempotent migration: existing driver accounts created before the
 * mandatory password setup feature must also replace their old credentials.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DriverPasswordMigration implements ApplicationRunner {

    private final MongoTemplate mongoTemplate;

    @Override
    public void run(ApplicationArguments args) {
        Query legacyDrivers = Query.query(
                Criteria.where("role").is(User.Role.DRIVER.name())
                        .and("mustChangePassword").exists(false)
        );
        var result = mongoTemplate.updateMulti(
                legacyDrivers,
                Update.update("mustChangePassword", true)
                        .set("refreshToken", null),
                User.class
        );
        if (result.getModifiedCount() > 0) {
            log.info("Marked {} legacy driver accounts for mandatory password setup",
                    result.getModifiedCount());
        }
    }
}
