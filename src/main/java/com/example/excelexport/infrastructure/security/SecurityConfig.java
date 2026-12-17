package com.example.excelexport.infrastructure.security;

import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configuration.WebSecurityConfigurerAdapter;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import javax.servlet.http.HttpServletResponse;

@Configuration
@EnableWebSecurity
public class SecurityConfig extends WebSecurityConfigurerAdapter {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    public SecurityConfig(JwtAuthenticationFilter jwtAuthenticationFilter) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
    }

    @Override
    protected void configure(HttpSecurity http) throws Exception {
        http
                // 无状态 Bearer token 鉴权，不使用 Cookie 会话，
                // 浏览器不会自动携带 Authorization 头，CSRF 攻击面不存在，故关闭。
                .csrf().disable()
                .sessionManagement()
                    .sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                .and()
                .exceptionHandling()
                    .authenticationEntryPoint((request, response, authException) ->
                            JwtAuthenticationFilter.writeUnauthorized(response))
                    .accessDeniedHandler((request, response, accessDeniedException) ->
                            JwtAuthenticationFilter.writeJsonError(
                                    response, HttpServletResponse.SC_FORBIDDEN, "无权访问"))
                .and()
                .authorizeRequests()
                    .antMatchers("/error").permitAll()
                    .antMatchers(HttpMethod.POST, "/api/auth/register", "/api/auth/login")
                        .permitAll()
                    .antMatchers("/api/**").authenticated()
                    .anyRequest().denyAll()
                .and()
                .addFilterBefore(jwtAuthenticationFilter,
                        UsernamePasswordAuthenticationFilter.class);
    }

    /**
     * JwtAuthenticationFilter 是 @Component，Spring Boot 会把它自动注册为 servlet 过滤器，
     * 与安全过滤链里的注册重复。禁用自动注册，让它只在安全链中运行一次。
     */
    @Bean
    public FilterRegistrationBean<JwtAuthenticationFilter> jwtFilterRegistration(
            JwtAuthenticationFilter filter) {
        FilterRegistrationBean<JwtAuthenticationFilter> registration =
                new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }
}
