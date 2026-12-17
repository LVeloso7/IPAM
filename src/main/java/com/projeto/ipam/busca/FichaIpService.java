package com.projeto.ipam.busca;

import java.util.Comparator;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.projeto.ipam.atividade.AtividadeRepository;
import com.projeto.ipam.comum.EnderecoRede;
import com.projeto.ipam.ip.EnderecoIpService;
import com.projeto.ipam.subrede.SubRedeService;

@Service
@Transactional(readOnly = true)
public class FichaIpService {

    private final EnderecoIpService enderecoIpService;
    private final SubRedeService subRedeService;
    private final AtividadeRepository atividades;

    public FichaIpService(EnderecoIpService enderecoIpService, SubRedeService subRedeService,
            AtividadeRepository atividades) {
        this.enderecoIpService = enderecoIpService;
        this.subRedeService = subRedeService;
        this.atividades = atividades;
    }

    public FichaIpResponse ficha(String texto) {
        // O mesmo validador estrito do cadastro: texto inválido vira 400.
        String ip = EnderecoRede.normalizarIp(texto);

        return new FichaIpResponse(
                ip,
                // Hoje há uma VRF só; com várias, a ficha mostraria o cadastro de cada uma.
                enderecoIpService.buscarEmTodasVrfs(ip).stream().findFirst().orElse(null),
                // A sub-rede mais específica que contém o IP (a de maior prefixo).
                subRedeService.buscarQueContem(ip).stream()
                        .max(Comparator.comparingInt(s -> prefixo(s.cidr())))
                        .orElse(null),
                atividades.buscar(ip).orElse(null));
    }

    private static int prefixo(String cidr) {
        return Integer.parseInt(cidr.substring(cidr.indexOf('/') + 1));
    }
}