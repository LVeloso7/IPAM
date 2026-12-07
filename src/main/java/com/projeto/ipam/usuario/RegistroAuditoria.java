package com.projeto.ipam.usuario;

import java.time.Instant;

import org.hibernate.annotations.Immutable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

// Registro somente de inclusão: o Hibernate nunca gera UPDATE para esta entidade.
@Entity
@Immutable
@Table(name = "auditoria_acesso")
public class RegistroAuditoria {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "ocorrido_em", nullable = false)
    private Instant ocorridoEm;

    @Column(name = "autor", nullable = false, length = 255)
    private String autor;

    @Column(name = "usuario_alvo", nullable = false, length = 255)
    private String usuarioAlvo;

    @Enumerated(EnumType.STRING)
    @Column(name = "acao", nullable = false, length = 30)
    private AcaoAuditoria acao;

    @Column(name = "valor_anterior", length = 30)
    private String valorAnterior;

    @Column(name = "valor_novo", length = 30)
    private String valorNovo;

    @Column(name = "motivo", columnDefinition = "text")
    private String motivo;

    protected RegistroAuditoria() {
    }

    RegistroAuditoria(String autor, String usuarioAlvo, AcaoAuditoria acao,
                      String valorAnterior, String valorNovo, String motivo) {
        this.ocorridoEm = Instant.now();
        this.autor = autor;
        this.usuarioAlvo = usuarioAlvo;
        this.acao = acao;
        this.valorAnterior = valorAnterior;
        this.valorNovo = valorNovo;
        this.motivo = motivo;
    }

    public Long getId() { return id; }
    public Instant getOcorridoEm() { return ocorridoEm; }
    public String getAutor() { return autor; }
    public String getUsuarioAlvo() { return usuarioAlvo; }
    public AcaoAuditoria getAcao() { return acao; }
    public String getValorAnterior() { return valorAnterior; }
    public String getValorNovo() { return valorNovo; }
    public String getMotivo() { return motivo; }
}