package com.graduacionesisamar.controlescolar.security.module;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Additional module allowed to use this explicitly designated GET lookup. */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface SchoolModuleReadAccess {
    String value();
}
