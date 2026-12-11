package com.projeto.ipam.exclusao;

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

// Somente inclusão: o Hibernate nunca gera UPDATE, e o banco recusa UPDATE/DELETE.
@Entity
@Immutable
@Table(name = "auditoria_exclusao")
public class RegistroExclusao {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "ocorrido_em", nullable = false)
    private Instant ocorridoEm;

    @Column(nullable = false, length = 255)
    private String autor;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TipoExclusao tipo;

    @Column(nullable = false, length = 255)
    private String identificacao;

    @Column(columnDefinition = "text")
    private String detalhes;

    @Column(columnDefinition = "text")
    private String motivo;

    protected RegistroExclusao() {
    }

    RegistroExclusao(String autor, TipoExclusao tipo, String identificacao, String detalhes, String motivo) {
        this.ocorridoEm = Instant.now();
        this.autor = autor;
        this.tipo = tipo;
        this.identificacao = identificacao;
        this.detalhes = detalhes;
        this.motivo = motivo;
    }

    public Long getId() { return id; }
    public Instant getOcorridoEm() { return ocorridoEm; }
    public String getAutor() { return autor; }
    public TipoExclusao getTipo() { return tipo; }
    public String getIdentificacao() { return identificacao; }
    public String getDetalhes() { return detalhes; }
    public String getMotivo() { return motivo; }
}