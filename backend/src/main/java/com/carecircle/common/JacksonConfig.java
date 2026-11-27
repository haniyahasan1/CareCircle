package com.carecircle.common;

import com.fasterxml.jackson.datatype.jsr310.ser.LocalTimeSerializer;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.format.DateTimeFormatter;

/**
 * Small adjustments to how JSON is written.
 *
 * <p>Times of day are sent as "08:00" rather than Jackson's default "08:00:00": schedules have
 * minute precision, and it's the format an HTML {@code <input type="time">} uses.
 * Reading still accepts either form.
 */
@Configuration
public class JacksonConfig {

    @Bean
    Jackson2ObjectMapperBuilderCustomizer timesOfDayAsHoursAndMinutes() {
        return builder -> builder.serializers(new LocalTimeSerializer(DateTimeFormatter.ofPattern("HH:mm")));
    }
}
