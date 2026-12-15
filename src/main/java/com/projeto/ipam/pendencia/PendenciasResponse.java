package com.projeto.ipam.pendencia;

import java.util.List;

import com.projeto.ipam.ip.EnderecoIpResponse;
import com.projeto.ipam.subrede.SubRedeResponse;

// Só uma das listas vem preenchida, conforme o alvo do tipo.
public record PendenciasResponse(
        TipoPendencia tipo,
        long total,
        int pagina,
        int tamanhoPagina,
        List<SubRedeResponse> subRedes,
        List<EnderecoIpResponse> ips,
        List<AtivoNaoCadastradoResponse> ativos) {
}