package com.projeto.ipam.atividade;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/*
 * Faixa IPv4 usada para dividir as consultas ao FortiAnalyzer.
 * O endereço fica num int (32 bits): dividir ao meio é só acender um bit.
 */
public record FaixaIpv4(int rede, int prefixo) {

    private static final Pattern CIDR =
            Pattern.compile("(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})/(\\d{1,2})");

    public FaixaIpv4 {
        if (prefixo < 0 || prefixo > 32) {
            throw new IllegalArgumentException("Prefixo fora de 0..32: " + prefixo);
        }
        if ((rede & mascara(prefixo)) != rede) {
            throw new IllegalArgumentException("Faixa desalinhada: o endereço não é o início da rede");
        }
    }

    public static FaixaIpv4 de(String cidr) {
        Matcher m = CIDR.matcher(cidr == null ? "" : cidr.trim());
        if (!m.matches()) {
            throw new IllegalArgumentException("Faixa IPv4 inválida (só IPv4 por enquanto): " + cidr);
        }
        int rede = 0;
        for (int i = 1; i <= 4; i++) {
            int octeto = Integer.parseInt(m.group(i));
            if (octeto > 255) {
                throw new IllegalArgumentException("Octeto acima de 255: " + cidr);
            }
            rede = (rede << 8) | octeto;
        }
        return new FaixaIpv4(rede, Integer.parseInt(m.group(5)));
    }

    public boolean podeDividir() {
        return prefixo < 32;
    }

    public List<FaixaIpv4> dividir() {
        if (!podeDividir()) {
            throw new IllegalStateException("Um /32 não pode ser dividido");
        }
        int novo = prefixo + 1;
        int bit = 1 << (32 - novo);
        return List.of(new FaixaIpv4(rede, novo), new FaixaIpv4(rede | bit, novo));
    }

    private static int mascara(int prefixo) {
        return prefixo == 0 ? 0 : -1 << (32 - prefixo);
    }

    @Override
    public String toString() {
        return ((rede >>> 24) & 255) + "." + ((rede >>> 16) & 255) + "."
                + ((rede >>> 8) & 255) + "." + (rede & 255) + "/" + prefixo;
    }
}