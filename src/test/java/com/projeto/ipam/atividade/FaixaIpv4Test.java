package com.projeto.ipam.atividade;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class FaixaIpv4Test {

    @Test
    void interpretaEFormata() {
        assertThat(FaixaIpv4.de("172.16.0.0/12")).hasToString("172.16.0.0/12");
        assertThat(FaixaIpv4.de(" 10.0.0.0/8 ")).hasToString("10.0.0.0/8");
    }

    @Test
    void recusaFaixaDesalinhadaOuInvalida() {
        assertThatThrownBy(() -> FaixaIpv4.de("10.0.0.1/8")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> FaixaIpv4.de("256.0.0.0/8")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> FaixaIpv4.de("10.0.0.0/33")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> FaixaIpv4.de("fd00::/8")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void divideAoMeio() {
        assertThat(FaixaIpv4.de("10.0.0.0/8").dividir()).extracting(Object::toString)
                .containsExactly("10.0.0.0/9", "10.128.0.0/9");
        assertThat(FaixaIpv4.de("192.168.4.0/23").dividir()).extracting(Object::toString)
                .containsExactly("192.168.4.0/24", "192.168.5.0/24");
    }

    @Test
    void umSlash32NaoDivide() {
        assertThat(FaixaIpv4.de("10.0.0.1/32").podeDividir()).isFalse();
        assertThat(FaixaIpv4.de("10.0.0.0/31").dividir()).extracting(Object::toString)
                .containsExactly("10.0.0.0/32", "10.0.0.1/32");
    }
}