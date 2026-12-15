package com.projeto.ipam.atividade;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import com.projeto.ipam.comum.DadoInvalidoException;
import com.projeto.ipam.comum.EnderecoRede;

/*
 * Transforma uma linha crua do FortiAnalyzer numa observação limpa.
 * Tudo que vem da rede é entrada não confiável: o próprio dispositivo escolhe o
 * nome com que aparece. Por isso, valida, limita o tamanho e remove caracteres
 * de controle antes de qualquer coisa chegar ao banco.
 */
public final class InterpretadorTopSources {

    private static final int MAX_HOSTNAME = 255;
    private static final int MAX_TEXTO = 100;
    private static final Pattern NOME_FORTIGATE = Pattern.compile("[A-Za-z0-9_-]{1,64}");
    private static final Pattern PARECE_IPV4 = Pattern.compile("\\d{1,3}(\\.\\d{1,3}){3}");
    private static final int MAX_ITENS_LISTA = 20;

    private InterpretadorTopSources() {
    }

    public static Optional<AtividadeObservada> interpretar(LinhaTopSources linha) {
        if (linha == null || linha.srcip() == null) {
            return Optional.empty();
        }
        String endereco;
        try {
            endereco = EnderecoRede.normalizarIp(linha.srcip().trim());
        } catch (DadoInvalidoException e) {
            return Optional.empty();
        }

        // Formato: "MAC,Tipo|MAC,Tipo". Par com MAC inválido é ignorado inteiro.
        List<String> macs = new ArrayList<>();
        List<String> tipos = new ArrayList<>();
        for (String par : partes(linha.macDevtypeAgg(), "\\|")) {
            String[] macETipo = par.split(",", 2);
            String mac;
            try {
                mac = EnderecoRede.normalizarMac(macETipo[0].trim());
            } catch (DadoInvalidoException e) {
                continue;
            }
            if (!macs.contains(mac)) {
                macs.add(mac);
            }
            String tipo = macETipo.length > 1 ? limpar(macETipo[1], MAX_TEXTO) : null;
            if (tipo != null && !tipos.contains(tipo)) {
                tipos.add(tipo);
            }
        }

        // Pode vir mais de um FortiGate (par em HA, tráfego por dois equipamentos).
        List<String> fortigates = partes(linha.fortigate(), ",").stream()
                .map(String::trim)
                .filter(f -> NOME_FORTIGATE.matcher(f).matches())
                .distinct()
                .toList();

        long sessoes = linha.sessions() == null || linha.sessions() < 0 ? 0 : linha.sessions();

        return Optional.of(new AtividadeObservada(
                endereco,
                fortigates,
                limpar(linha.srcintf(), MAX_TEXTO),
                hostname(linha.srcipHostname(), endereco),
                List.copyOf(macs),
                List.copyOf(tipos),
                sessoes));
    }

    // Sem nome conhecido, o FortiGate repete o IP: isso não é hostname.
    private static String hostname(String valor, String endereco) {
        String nome = limpar(valor, MAX_HOSTNAME);
        if (nome == null || nome.equals(endereco)
                || PARECE_IPV4.matcher(nome).matches() || nome.contains(":")) {
            return null;
        }
        return nome;
    }

    private static String limpar(String valor, int maximo) {
        if (valor == null) {
            return null;
        }
        String texto = valor.replaceAll("\\p{Cntrl}", "").trim();
        if (texto.isEmpty()) {
            return null;
        }
        return texto.length() > maximo ? texto.substring(0, maximo) : texto;
    }

    private static List<String> partes(String valor, String separador) {
        if (valor == null || valor.isBlank()) {
            return List.of();
        }
        return Arrays.stream(valor.split(separador)).filter(p -> !p.isBlank()).toList();
    }

    public static List<AtividadeObservada> consolidar(List<AtividadeObservada> observacoes) {
        Map<String, AtividadeObservada> porEndereco = new LinkedHashMap<>();
        for (AtividadeObservada o : observacoes) {
            porEndereco.merge(o.endereco(), o, InterpretadorTopSources::juntar);
        }
        return List.copyOf(porEndereco.values());
    }

    private static AtividadeObservada juntar(AtividadeObservada a, AtividadeObservada b) {
        return new AtividadeObservada(
                a.endereco(),
                unir(a.fortigates(), b.fortigates()),
                a.interfaceOrigem() != null ? a.interfaceOrigem() : b.interfaceOrigem(),
                a.hostname() != null ? a.hostname() : b.hostname(),
                unir(a.macs(), b.macs()),
                unir(a.tiposDispositivo(), b.tiposDispositivo()),
                somar(a.sessoes(), b.sessoes()));
    }

    // União sem repetição e com tamanho limitado: um IP com centenas de linhas
    // não pode virar uma lista sem fim no banco.
    private static List<String> unir(List<String> a, List<String> b) {
        Set<String> itens = new LinkedHashSet<>(a);
        for (String item : b) {
            if (itens.size() >= MAX_ITENS_LISTA) {
                break;
            }
            itens.add(item);
        }
        return List.copyOf(itens);
    }

    // Soma saturada: um valor absurdo vindo da rede não estoura o long.
    private static long somar(long a, long b) {
        long soma = a + b;
        return soma < 0 ? Long.MAX_VALUE : soma;
    }
}