package com.platform.storefront.tracing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import com.platform.storefront.fixture.RecordedSpans;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.context.Scope;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.invocation.InvocationOnMock;
import software.amazon.awssdk.core.SdkRequest;
import software.amazon.awssdk.core.interceptor.Context;
import software.amazon.awssdk.core.interceptor.ExecutionAttributes;
import software.amazon.awssdk.core.interceptor.ExecutionInterceptor;

class ParentSpanOnlyInterceptorTest {

    private static final String GATED_HOOK = "modifyRequest";

    private final RecordedSpans spans = new RecordedSpans();
    private final ExecutionAttributes attributes = new ExecutionAttributes();
    private final SdkRequest originalRequest = mock(SdkRequest.class);
    private final SdkRequest tracedRequest = mock(SdkRequest.class);
    private final Context.ModifyRequest modifyRequestContext = mock(Context.ModifyRequest.class);

    private ExecutionInterceptor delegate;
    private ParentSpanOnlyInterceptor interceptor;
    private Object lastDelegateResult;

    @BeforeEach
    void setUp() {
        delegate = mock(ExecutionInterceptor.class, withSettings().defaultAnswer(this::distinctResult));
        interceptor = new ParentSpanOnlyInterceptor(delegate);
        when(modifyRequestContext.request()).thenReturn(originalRequest);
    }

    @Test
    void modifyRequest_shouldReturnDelegateRequest_whenValidParentSpanIsCurrent() {
        when(delegate.modifyRequest(modifyRequestContext, attributes)).thenReturn(tracedRequest);

        var result = withParentSpan(() -> interceptor.modifyRequest(modifyRequestContext, attributes));

        assertThat(result).isSameAs(tracedRequest);
    }

    @Test
    void modifyRequest_shouldReturnOriginalRequestWithoutDelegating_whenNoSpanIsCurrent() {
        var result = interceptor.modifyRequest(modifyRequestContext, attributes);

        assertThat(result).isSameAs(originalRequest);
        verify(delegate, never()).modifyRequest(any(), any());
    }

    @Test
    void modifyRequest_shouldReturnOriginalRequestWithoutDelegating_whenCurrentSpanContextIsInvalid() {
        var result = withInvalidSpan(() -> interceptor.modifyRequest(modifyRequestContext, attributes));

        assertThat(result).isSameAs(originalRequest);
        verify(delegate, never()).modifyRequest(any(), any());
    }

    @Test
    void parentSpanOnlyInterceptor_shouldOverrideEveryExecutionInterceptorHook() {
        var overridden = Arrays.stream(ParentSpanOnlyInterceptor.class.getDeclaredMethods())
                .map(ParentSpanOnlyInterceptorTest::signature)
                .toList();

        assertThat(Arrays.stream(ExecutionInterceptor.class.getMethods()).map(ParentSpanOnlyInterceptorTest::signature))
                .isSubsetOf(overridden);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("forwardedHooks")
    void forwardedHook_shouldPassCallAndResultThrough_whenValidParentSpanIsCurrent(String name, Method hook) {
        withParentSpan(() -> assertForwarded(hook));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("forwardedHooks")
    void forwardedHook_shouldPassCallAndResultThrough_whenNoSpanIsCurrent(String name, Method hook) {
        assertForwarded(hook);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("forwardedHooks")
    void forwardedHook_shouldPassCallAndResultThrough_whenCurrentSpanContextIsInvalid(String name, Method hook) {
        withInvalidSpan(() -> assertForwarded(hook));
    }

    static Stream<Arguments> forwardedHooks() {
        return Arrays.stream(ParentSpanOnlyInterceptor.class.getDeclaredMethods())
                .filter(method -> Modifier.isPublic(method.getModifiers()) && !method.isSynthetic())
                .filter(method -> !method.getName().equals(GATED_HOOK))
                .map(method -> Arguments.of(method.getName(), method));
    }

    private Object assertForwarded(Method hook) {
        var arguments = Arrays.stream(hook.getParameterTypes())
                .map(type -> type == ExecutionAttributes.class ? attributes : mock(type))
                .toArray();

        var result = invoke(hook, interceptor, arguments);

        invoke(interfaceHook(hook), verify(delegate), arguments);
        assertThat(result).isSameAs(lastDelegateResult);
        return result;
    }

    private <T> T withParentSpan(Supplier<T> action) {
        var parent = spans.startParent();
        try (Scope ignored = parent.makeCurrent()) {
            return action.get();
        } finally {
            parent.end();
        }
    }

    private static <T> T withInvalidSpan(Supplier<T> action) {
        try (Scope ignored = Span.wrap(SpanContext.getInvalid()).makeCurrent()) {
            return action.get();
        }
    }

    private Object distinctResult(InvocationOnMock invocation) {
        var returnType = invocation.getMethod().getReturnType();
        if (returnType == void.class) {
            lastDelegateResult = null;
        } else if (returnType == Optional.class) {
            lastDelegateResult = Optional.of(new Object());
        } else if (returnType == Throwable.class) {
            lastDelegateResult = new IllegalStateException("delegate result");
        } else {
            lastDelegateResult = mock(returnType);
        }
        return lastDelegateResult;
    }

    private static Object invoke(Method hook, Object target, Object[] arguments) {
        try {
            return hook.invoke(target, arguments);
        } catch (IllegalAccessException | InvocationTargetException e) {
            throw new IllegalStateException("Hook " + hook.getName() + " is not invocable", e);
        }
    }

    private static Method interfaceHook(Method hook) {
        try {
            return ExecutionInterceptor.class.getMethod(hook.getName(), hook.getParameterTypes());
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException("Hook " + hook.getName() + " is not an ExecutionInterceptor hook", e);
        }
    }

    private static String signature(Method method) {
        return method.getName() + Arrays.toString(method.getParameterTypes());
    }
}
