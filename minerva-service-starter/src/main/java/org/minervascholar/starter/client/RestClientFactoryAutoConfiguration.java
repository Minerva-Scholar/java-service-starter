package org.minervascholar.starter.client;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.boot.restclient.autoconfigure.RestClientAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.web.client.RestClient;

@AutoConfiguration(after = RestClientAutoConfiguration.class)
@ConditionalOnClass({RestClientAutoConfiguration.class, ClientHttpRequestFactoryBuilder.class})
@ConditionalOnBean(RestClient.Builder.class)
@EnableConfigurationProperties(HttpClientProperties.class)
public class RestClientFactoryAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    RestClientFactory restClientFactory(
            ObjectProvider<RestClient.Builder> restClientBuilder,
            ObjectProvider<ClientHttpRequestFactoryBuilder<?>> requestFactoryBuilder,
            ObjectProvider<HttpClientSettings> httpClientSettings,
            HttpClientProperties properties
    ) {
        return new RestClientFactory(
                restClientBuilder::getObject,
                requestFactoryBuilder.getIfAvailable(ClientHttpRequestFactoryBuilder::detect),
                httpClientSettings.getIfAvailable(HttpClientSettings::defaults)
                        .withTimeouts(properties.connectTimeout(), properties.readTimeout())
        );
    }
}
