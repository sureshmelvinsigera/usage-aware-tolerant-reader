package org.springframework.stereotype;
import java.lang.annotation.*;
/** Offline compile stub with the same name and retention as Spring's annotation. */
@Target(ElementType.TYPE) @Retention(RetentionPolicy.RUNTIME) @Documented @Component
public @interface Service { String value() default ""; }
