package com.genesis_young.genesis_drop.user.security;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * The handler needs an {@code X-Device-Proof} header: a fresh, single-use server
 * challenge signed by the device key ({@code DeviceProofService}). The proven device
 * id is then available through {@link DeviceProofInterceptor#provenDeviceId}.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RequireDeviceProof {
    /**
     * When true (default) the JWT must already carry a "did" claim equal to the
     * proven device. Only "resume" (which is how a token obtains its did) sets false.
     */
    boolean requireBoundToken() default true;
}
