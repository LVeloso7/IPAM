package com.projeto.ipam.painel;

// Contagens de cadastro incompleto. Cada número aponta algo a revisar, não um erro.
public record QualidadeResponse(
        long subRedesSemVlan,
        long subRedesSemGateway,
        long ipsSemHostname,
        long ipsSemResponsavel,
        long ipsParaRevisar,
        long subRedesSemIps,
        long ipsNuncaVistos,
        long ipsSemAtividade,
        long ipsAtivosNaoCadastrados) {
}
