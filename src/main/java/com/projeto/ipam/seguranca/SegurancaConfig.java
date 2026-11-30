package com.projeto.ipam.seguranca;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

import jakarta.servlet.http.HttpServletResponse;

@Configuration
@EnableWebSecurity
public class SegurancaConfig {

    @Bean
    public SecurityFilterChain filtroDeSeguranca(HttpSecurity http) throws Exception {
        http
            // CSRF: será ativado com token na integração com o AD.
            // Até lá, o cookie de sessão usa SameSite=Strict (ver application.yml).
            .csrf(csrf -> csrf.disable())
            .authorizeHttpRequests(regras -> regras
                    .requestMatchers("/actuator/health", "/api/auth/login").permitAll()
                    .anyRequest().authenticated())
            // Basic continua disponível para scripts e testes pelo terminal.
            .httpBasic(Customizer.withDefaults())
            // 401 sem o cabeçalho WWW-Authenticate: o navegador não abre mais o pop-up.
            .exceptionHandling(excecoes -> excecoes
                    .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
            .logout(saida -> saida
                    .logoutUrl("/api/auth/logout")
                    .logoutSuccessHandler((requisicao, resposta, autenticacao) ->
                            resposta.setStatus(HttpServletResponse.SC_NO_CONTENT)));

        return http.build();
    }

    @Bean
    public PasswordEncoder codificadorDeSenha() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    // Usuário de desenvolvimento, com as mesmas credenciais do .env.
    // Na integração com o AD, este é o único bean que será substituído.
    @Bean
    public UserDetailsService usuarios(@Value("${spring.security.user.name}") String nome,
                                       @Value("${spring.security.user.password}") String senha,
                                       PasswordEncoder codificador) {
        return new InMemoryUserDetailsManager(User.withUsername(nome)
                .password(codificador.encode(senha))
                .roles("ADMIN")
                .build());
    }

    @Bean
    public AuthenticationManager gerenciadorDeAutenticacao(UserDetailsService usuarios,
                                                          PasswordEncoder codificador) {
        DaoAuthenticationProvider provedor = new DaoAuthenticationProvider(usuarios);
        provedor.setPasswordEncoder(codificador);
        return new ProviderManager(provedor);
    }
}