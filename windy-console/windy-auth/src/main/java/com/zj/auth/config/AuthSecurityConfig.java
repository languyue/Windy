package com.zj.auth.config;

import com.zj.auth.entity.Constants;
import com.zj.auth.handler.AuthenticationTokenFilter;
import com.zj.auth.handler.LogoutSuccessHandlerImpl;
import com.zj.auth.handler.UserAccessDecisionManager;
import com.zj.auth.handler.UserAccessDeniedHandler;
import com.zj.auth.handler.UserNotLoginHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.security.config.annotation.ObjectPostProcessor;
import org.springframework.security.config.annotation.method.configuration.EnableGlobalMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.WebSecurityConfigurerAdapter;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.access.intercept.FilterSecurityInterceptor;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.firewall.HttpFirewall;
import org.springframework.security.web.firewall.StrictHttpFirewall;

@EnableGlobalMethodSecurity(prePostEnabled = true, securedEnabled = true)
public class AuthSecurityConfig extends WebSecurityConfigurerAdapter {
    private final AuthenticationTokenFilter authenticationTokenFilter;
    private final LogoutSuccessHandlerImpl logoutSuccessHandler;
    private final UserAccessDecisionManager accessDecisionManager;

    public AuthSecurityConfig(LogoutSuccessHandlerImpl logoutSuccessHandler,
                              UserAccessDecisionManager accessDecisionManager,
                              AuthenticationTokenFilter authenticationTokenFilter) {
        this.logoutSuccessHandler = logoutSuccessHandler;
        this.accessDecisionManager = accessDecisionManager;
        this.authenticationTokenFilter = authenticationTokenFilter;
    }

    @Override
    protected void configure(HttpSecurity httpSecurity) throws Exception {
        httpSecurity.csrf().disable()
                .exceptionHandling()
                .accessDeniedHandler(new UserAccessDeniedHandler())
                .authenticationEntryPoint(new UserNotLoginHandler()).and()
                .sessionManagement().sessionCreationPolicy(SessionCreationPolicy.STATELESS).and()
                .authorizeRequests()
                .antMatchers(Constants.USER_LOGIN_URL).permitAll()
                .antMatchers(Constants.SSO_API_PREFIX + "/**").permitAll()
                .antMatchers("/css/**", "/js/**", "/images/**", "/webjars/**", "/static/**").permitAll()
                .anyRequest().authenticated()
                .withObjectPostProcessor(new ObjectPostProcessor<FilterSecurityInterceptor>() {
                    @Override
                    public <O extends FilterSecurityInterceptor> O postProcess(O o) {
                        o.setAccessDecisionManager(accessDecisionManager);
                        return o;
                    }
                })
                .and()
                .anonymous().disable()
                .headers().frameOptions().disable();
        httpSecurity.logout().logoutUrl(Constants.USER_LOGOUT_URL).logoutSuccessHandler(logoutSuccessHandler);
        httpSecurity.addFilterBefore(authenticationTokenFilter, UsernamePasswordAuthenticationFilter.class);
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public HttpFirewall allowUrlEncodedSlashHttpFirewall() {
        StrictHttpFirewall firewall = new StrictHttpFirewall();
        firewall.setAllowUrlEncodedDoubleSlash(true);
        return firewall;
    }
}
