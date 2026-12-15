package com.projeto.ipam.atividade;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.util.Collection;
import java.util.Set;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

public final class CredenciaisFortiAnalyzer {

    private CredenciaisFortiAnalyzer() {
    }

    /*
     * Lê a chave da API de um arquivo. Recusa o arquivo se grupo ou outros
     * puderem ler (como o SSH faz com chaves privadas). Nenhuma mensagem
     * de erro inclui o conteúdo do arquivo.
     */
    public static String lerChave(Path arquivo) {
        try {
            try {
                Set<PosixFilePermission> permissoes = Files.getPosixFilePermissions(arquivo);
                boolean exposto = permissoes.stream().anyMatch(p ->
                        p.name().startsWith("GROUP_") || p.name().startsWith("OTHERS_"));
                if (exposto) {
                    throw new IllegalStateException(
                            "O arquivo da chave do FortiAnalyzer está acessível a outros usuários. Use: chmod 600 " + arquivo);
                }
            } catch (UnsupportedOperationException semPosix) {
                // Sistema de arquivos sem permissões POSIX: segue sem a checagem.
            }
            String chave = Files.readString(arquivo).strip();
            if (chave.isEmpty() || chave.chars().anyMatch(Character::isWhitespace)) {
                throw new IllegalStateException("O arquivo da chave está vazio ou em formato inesperado: " + arquivo);
            }
            return chave;
        } catch (IOException e) {
            throw new IllegalStateException("Não foi possível ler o arquivo da chave: " + arquivo, e);
        }
    }

    /*
     * Truststore só com a CA interna: o IPAM confia no FortiAnalyzer, e não
     * em qualquer certificado que o cacerts global aceitaria.
     */
    public static SSLContext contextoTls(Path pemDaCa) {
        try (InputStream entrada = Files.newInputStream(pemDaCa)) {
            Collection<? extends Certificate> certificados =
                    CertificateFactory.getInstance("X.509").generateCertificates(entrada);
            if (certificados.isEmpty()) {
                throw new IllegalStateException("Nenhum certificado encontrado em " + pemDaCa);
            }
            KeyStore confiaveis = KeyStore.getInstance(KeyStore.getDefaultType());
            confiaveis.load(null, null);
            int i = 0;
            for (Certificate c : certificados) {
                confiaveis.setCertificateEntry("ca-" + i++, c);
            }
            TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            tmf.init(confiaveis);
            SSLContext tls = SSLContext.getInstance("TLS");
            tls.init(null, tmf.getTrustManagers(), null);
            return tls;
        } catch (IOException | GeneralSecurityException e) {
            throw new IllegalStateException("Certificado da CA inválido: " + pemDaCa, e);
        }
    }
}