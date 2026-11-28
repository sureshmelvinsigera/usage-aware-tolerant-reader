package org.springframework.kafka.annotation;
import java.lang.annotation.*;
/** Offline compile stub with the same name, attributes used here, and retention as Spring Kafka's annotation. */
@Target({ElementType.METHOD, ElementType.TYPE, ElementType.ANNOTATION_TYPE}) @Retention(RetentionPolicy.RUNTIME) @Documented
public @interface KafkaListener { String id() default ""; String[] topics() default {}; String groupId() default ""; }
