package org.minervascholar.starter.web;

import java.lang.reflect.Method;
import java.net.URI;
import java.util.function.Consumer;
import org.aopalliance.intercept.MethodInterceptor;
import org.aopalliance.intercept.MethodInvocation;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.web.servlet.mvc.method.annotation.MvcUriComponentsBuilder;
import org.springframework.web.util.UriComponentsBuilder;

public final class Locations {

    private Locations() {
    }

    public static <C> URI of(Class<C> controllerType, Consumer<C> getMethodCall) {
        MethodCallRecorder recorder = new MethodCallRecorder();
        getMethodCall.accept(recordingProxy(controllerType, recorder));
        if (recorder.method == null) {
            throw new IllegalStateException("No controller method was called to build the Location of " + controllerType.getName());
        }
        return MvcUriComponentsBuilder
                .fromMethod(UriComponentsBuilder.newInstance(), controllerType, recorder.method, recorder.arguments)
                .build()
                .toUri();
    }

    // O MvcUriComponentsBuilder.controller(...) também cria proxy do tipo de retorno e falha com records (classes final).
    private static <C> C recordingProxy(Class<C> controllerType, MethodCallRecorder recorder) {
        ProxyFactory factory = new ProxyFactory();
        factory.setTargetClass(controllerType);
        factory.setProxyTargetClass(true);
        factory.addAdvice(recorder);
        return controllerType.cast(factory.getProxy(controllerType.getClassLoader()));
    }

    private static final class MethodCallRecorder implements MethodInterceptor {

        private Method method;
        private Object[] arguments;

        @Override
        public Object invoke(MethodInvocation invocation) {
            method = invocation.getMethod();
            arguments = invocation.getArguments();
            return null;
        }
    }
}
