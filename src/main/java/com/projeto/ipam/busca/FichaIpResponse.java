package com.projeto.ipam.busca;

import com.projeto.ipam.atividade.AtividadeDetalheResponse;
import com.projeto.ipam.ip.EnderecoIpResponse;
import com.projeto.ipam.subrede.SubRedeResponse;

// Cada parte pode ser null: um IP pode não estar cadastrado, não estar em nenhuma
// sub-rede ou nunca ter sido visto no tráfego.
public record FichaIpResponse(
        String endereco,
        EnderecoIpResponse cadastro,
        SubRedeResponse subRede,
        AtividadeDetalheResponse atividade) {
}