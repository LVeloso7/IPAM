package com.projeto.ipam.usuario;

import java.time.Duration;
import java.time.Instant;

import com.projeto.ipam.seguranca.Perfil;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "usuario")
public class Usuario {

    private static final Duration INTERVALO_REGISTRO_ACESSO = Duration.ofMinutes(5);

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "login", nullable = false, updatable = false, length = 255)
    private String login;

    @Enumerated(EnumType.STRING)
    @Column(name = "perfil", nullable = false, length = 20)
    private Perfil perfil;

    @Column(name = "ativo", nullable = false)
    private boolean ativo;

    @Column(name = "criado_em", nullable = false, updatable = false)
    private Instant criadoEm;

    @Column(name = "ultimo_acesso")
    private Instant ultimoAcesso;

    protected Usuario() {
    }

    public Usuario(String login, Perfil perfil) {
        this.login = login;
        this.perfil = perfil;
        this.ativo = true;
        this.criadoEm = Instant.now();
    }

    void alterarPerfil(Perfil novo) {
        this.perfil = novo;
    }

    void desativar() {
        this.ativo = false;
    }

    void reativar() {
        this.ativo = true;
    }

    // Grava o último acesso no máximo a cada 5 minutos, para não escrever no banco a cada requisição.
    void registrarAcesso(Instant agora) {
        if (ultimoAcesso == null || ultimoAcesso.plus(INTERVALO_REGISTRO_ACESSO).isBefore(agora)) {
            this.ultimoAcesso = agora;
        }
    }

    public Long getId() { return id; }
    public String getLogin() { return login; }
    public Perfil getPerfil() { return perfil; }
    public boolean isAtivo() { return ativo; }
    public Instant getCriadoEm() { return criadoEm; }
    public Instant getUltimoAcesso() { return ultimoAcesso; }
}