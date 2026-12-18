package com.projeto.ipam.seguranca;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.access.hierarchicalroles.RoleHierarchyImpl;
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
import org.springframework.security.web.access.intercept.AuthorizationFilter;

import com.projeto.ipam.usuario.UsuarioService;

import jakarta.servlet.http.HttpServletResponse;

@Configuration
@EnableWebSecurity
public class SegurancaConfig {

        @Bean
        public SecurityFilterChain filtroDeSeguranca(HttpSecurity http, UsuarioService usuarioService)
                        throws Exception {
                http
                                .csrf(csrf -> csrf
                                                // O login não exige token (ver explicação na documentação do projeto).
                                                .ignoringRequestMatchers("/api/auth/login")
                                                // Credencial explícita no cabeçalho (scripts): o navegador não a envia
                                                // sozinho.
                                                .ignoringRequestMatchers(requisicao -> requisicao
                                                                .getHeader(HttpHeaders.AUTHORIZATION) != null))

                                .addFilterBefore(new FiltroPerfilVigente(usuarioService), AuthorizationFilter.class)

                                // A matriz de perfis. A ordem importa: vale a primeira regra que corresponder.
                                .authorizeHttpRequests(regras -> regras

                                                .requestMatchers(HttpMethod.GET, "/api/coletas")
                                                .hasRole("ADMINISTRACAO")
                                                .requestMatchers(HttpMethod.POST, "/api/coletas/retroativa")
                                                .hasRole("ADMINISTRACAO")

                                                // Liberado a todos os perfis por enquanto; para restringir, troque por
                                                // hasAnyRole(...).
                                                .requestMatchers(HttpMethod.POST,
                                                                "/api/sub-redes/*/atividade/atualizar")
                                                .authenticated()

                                                .requestMatchers("/actuator/health", "/api/auth/login").permitAll()
                                                .requestMatchers("/api/auth/**").authenticated()

                                                // Gestão de usuários: só Administração, inclusive a consulta.
                                                .requestMatchers("/api/usuarios", "/api/usuarios/**")
                                                .hasRole("ADMINISTRACAO")
                                                .requestMatchers("/api/auditoria/**").hasRole("ADMINISTRACAO")
                                                // Leitura: qualquer consulta.
                                                .requestMatchers(HttpMethod.GET, "/api/**").hasRole("LEITURA")

                                                // Administração: a estrutura do endereçamento.
                                                .requestMatchers("/api/vrfs", "/api/vrfs/*").hasRole("ADMINISTRACAO")
                                                .requestMatchers("/api/dominios", "/api/dominios/*")
                                                .hasRole("ADMINISTRACAO")
                                                .requestMatchers("/api/vlans-padrao", "/api/vlans-padrao/**")
                                                .hasRole("ADMINISTRACAO")
                                                .requestMatchers(HttpMethod.DELETE, "/api/sub-redes/*")
                                                .hasRole("ADMINISTRACAO")

                                                // Operação: as demais alterações (IPs, sub-redes, VLANs dos domínios).
                                                .requestMatchers("/api/**").hasRole("OPERACAO")

                                                .anyRequest().authenticated())

                                // Basic continua disponível para scripts; com o Entra, ficará restrito ao
                                // desenvolvimento.
                                .httpBasic(Customizer.withDefaults())
                                .exceptionHandling(excecoes -> excecoes
                                                .authenticationEntryPoint(
                                                                new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED))
                                                .accessDeniedHandler(new NegacaoDeAcessoHandler()))
                                .logout(saida -> saida
                                                .logoutUrl("/api/auth/logout")
                                                .logoutSuccessHandler((requisicao, resposta, autenticacao) -> resposta
                                                                .setStatus(HttpServletResponse.SC_NO_CONTENT)));

                return http.build();
        }

        // Administração inclui Operação, que inclui Leitura.
        @Bean
        static RoleHierarchy hierarquiaDePerfis() {
                return RoleHierarchyImpl.withDefaultRolePrefix()
                                .role(Perfil.ADMINISTRACAO.name()).implies(Perfil.OPERACAO.name())
                                .role(Perfil.OPERACAO.name()).implies(Perfil.LEITURA.name())
                                .build();
        }

        @Bean
        public PasswordEncoder codificadorDeSenha() {
                return PasswordEncoderFactories.createDelegatingPasswordEncoder();
        }

        // Usuários de desenvolvimento. O perfil vem do banco; aqui só se confirma a
        // senha.
        // IPAM_DEV_USUARIOS_EXTRAS permite testar a gestão de usuários com várias
        // pessoas (só em desenvolvimento).
        @Bean
        public UserDetailsService usuarios(@Value("${spring.security.user.name}") String nome,
                        @Value("${spring.security.user.password}") String senha,
                        @Value("${IPAM_DEV_USUARIOS_EXTRAS:}") String extras,
                        PasswordEncoder codificador) {
                String senhaCodificada = codificador.encode(senha);
                InMemoryUserDetailsManager gerenciador = new InMemoryUserDetailsManager();
                Stream.concat(Stream.of(nome), Arrays.stream(extras.split(",")))
                                .map(String::strip)
                                .filter(login -> !login.isEmpty())
                                .distinct()
                                .forEach(login -> gerenciador.createUser(
                                                User.withUsername(login).password(senhaCodificada)
                                                                .authorities(List.of()).build()));
                return gerenciador;
        }

        @Bean
        public AuthenticationManager gerenciadorDeAutenticacao(UserDetailsService usuarios,
                        PasswordEncoder codificador) {
                DaoAuthenticationProvider provedor = new DaoAuthenticationProvider(usuarios);
                provedor.setPasswordEncoder(codificador);
                return new ProviderManager(provedor);
        }
}