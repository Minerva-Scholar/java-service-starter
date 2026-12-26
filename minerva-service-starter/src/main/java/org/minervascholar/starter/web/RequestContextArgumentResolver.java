package org.minervascholar.starter.web;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.MethodParameter;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

public class RequestContextArgumentResolver implements HandlerMethodArgumentResolver {

    private final RequestContextExtractor requestContextExtractor;

    public RequestContextArgumentResolver(RequestContextExtractor requestContextExtractor) {
        this.requestContextExtractor = requestContextExtractor;
    }

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return RequestContext.class.isAssignableFrom(parameter.getParameterType());
    }

    @Override
    public Object resolveArgument(
            MethodParameter parameter,
            ModelAndViewContainer mavContainer,
            NativeWebRequest webRequest,
            WebDataBinderFactory binderFactory
    ) {
        HttpServletRequest request = webRequest.getNativeRequest(HttpServletRequest.class);
        if (request == null) {
            throw new IllegalStateException("Current request is not an HttpServletRequest.");
        }
        return requestContextExtractor.extract(request);
    }
}
