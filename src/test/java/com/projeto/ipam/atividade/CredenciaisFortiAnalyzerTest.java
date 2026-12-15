package com.projeto.ipam.atividade;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CredenciaisFortiAnalyzerTest {

    @TempDir
    Path pasta;

    private Path chave(String permissoes) throws IOException {
        Path arquivo = pasta.resolve("chave");
        Files.writeString(arquivo, "abc123XYZ\n");
        Files.setPosixFilePermissions(arquivo, PosixFilePermissions.fromString(permissoes));
        return arquivo;
    }

    @Test
    void leChaveDeArquivoProtegido() throws IOException {
        assertThat(CredenciaisFortiAnalyzer.lerChave(chave("rw-------"))).isEqualTo("abc123XYZ");
    }

    @Test
    void recusaChaveLegivelPorOutrosSemExporOConteudo() throws IOException {
        Path arquivo = chave("rw-r--r--");

        assertThatThrownBy(() -> CredenciaisFortiAnalyzer.lerChave(arquivo))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("chmod 600")
                .hasMessageNotContaining("abc123XYZ");
    }

    @Test
    void recusaArquivoSemCertificado() throws IOException {
        Path pem = pasta.resolve("ca.pem");
        Files.writeString(pem, "isto não é um certificado");

        assertThatThrownBy(() -> CredenciaisFortiAnalyzer.contextoTls(pem))
                .isInstanceOf(IllegalStateException.class);
    }
}