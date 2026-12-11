package com.projeto.ipam.vlan;

// Projeção: uma VLAN deste domínio usada por uma sub-rede de outro domínio.
public interface VlanUsadaPorOutro {
    Integer getNumero();
    String getNome();
    String getCidr();
    String getDominioUsuario();
}
