package com.projeto.ipam.painel;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.projeto.ipam.comum.EnderecoRede;
import com.projeto.ipam.dominio.DominioRepository;
import com.projeto.ipam.ip.EnderecoIpRepository;
import com.projeto.ipam.pendencia.PendenciaService;
import com.projeto.ipam.pendencia.TipoPendencia;
import com.projeto.ipam.subrede.OcupacaoResponse;
import com.projeto.ipam.subrede.SubRede;
import com.projeto.ipam.subrede.SubRedeRepository;
import com.projeto.ipam.subrede.SubRedeService;
import com.projeto.ipam.vlan.VlanRepository;
import com.projeto.ipam.vrf.VrfRepository;

@Service
@Transactional(readOnly = true)
public class PainelService {

    private final VrfRepository vrfRepository;
    private final DominioRepository dominioRepository;
    private final SubRedeRepository subRedeRepository;
    private final VlanRepository vlanRepository;
    private final EnderecoIpRepository enderecoIpRepository;
    private final SubRedeService subRedeService;
    private final JdbcTemplate jdbc;
    private final PendenciaService pendencias;

    public PainelService(VrfRepository vrfRepository, DominioRepository dominioRepository,
            SubRedeRepository subRedeRepository, VlanRepository vlanRepository,
            EnderecoIpRepository enderecoIpRepository, SubRedeService subRedeService,
            JdbcTemplate jdbc, PendenciaService pendencias) {
        this.vrfRepository = vrfRepository;
        this.dominioRepository = dominioRepository;
        this.subRedeRepository = subRedeRepository;
        this.vlanRepository = vlanRepository;
        this.enderecoIpRepository = enderecoIpRepository;
        this.subRedeService = subRedeService;
        this.jdbc = jdbc;
        this.pendencias = pendencias;
    }

    public ResumoResponse resumo() {
        return new ResumoResponse(
                vrfRepository.count(),
                dominioRepository.count(),
                subRedeRepository.count(),
                vlanRepository.count(),
                enderecoIpRepository.count());
    }

    /*
     * Ocupação de cada domínio = soma das sub-redes de TOPO do domínio: as sem mãe
     * ou cuja mãe pertence a outro domínio. A ocupação de uma sub-rede já inclui as
     * filhas; somar todas contaria cada filha duas vezes.
     */
    public List<DominioOcupacaoResponse> ocupacaoPorDominio() {
        List<SubRede> todas = subRedeRepository.findAll();
        Map<Long, EnderecoRede.Ocupacao> ocupacoes = subRedeService.calcularOcupacoes(todas);

        // getId() de uma associação preguiçosa não dispara consulta no Hibernate.
        Map<Long, Long> dominioDaSubRede = todas.stream()
                .collect(Collectors.toMap(SubRede::getId, s -> s.getDominio().getId()));

        Map<Long, List<SubRede>> porDominio = todas.stream()
                .collect(Collectors.groupingBy(s -> s.getDominio().getId()));

        Map<Long, Long> ipsPorDominio = jdbc.query("""
                SELECT s.dominio_id, COUNT(*) AS quantidade
                FROM endereco_ip i
                JOIN sub_rede s ON s.id = i.sub_rede_id
                GROUP BY s.dominio_id
                """,
                (rs, n) -> Map.entry(rs.getLong("dominio_id"), rs.getLong("quantidade")))
                .stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));

        return dominioRepository.findAll(Sort.by("nome")).stream()
                .map(dominio -> {
                    List<SubRede> doDominio = porDominio.getOrDefault(dominio.getId(), List.of());
                    BigInteger total = BigInteger.ZERO;
                    BigInteger ocupados = BigInteger.ZERO;
                    for (SubRede s : doDominio) {
                        boolean topo = s.getPai() == null
                                || !dominio.getId().equals(dominioDaSubRede.get(s.getPai().getId()));
                        boolean ipv4 = !s.getCidr().contains(":");
                        if (topo && ipv4) {
                            EnderecoRede.Ocupacao o = ocupacoes.get(s.getId());
                            total = total.add(o.total());
                            ocupados = ocupados.add(o.ocupados());
                        }
                    }
                    return new DominioOcupacaoResponse(
                            dominio.getId(),
                            dominio.getNome(),
                            doDominio.size(),
                            ipsPorDominio.getOrDefault(dominio.getId(), 0L),
                            new OcupacaoResponse(total.toString(), ocupados.toString(), percentual(ocupados, total)));
                })
                .toList();
    }

    // Mesmas regras da página de pendências: o número clicado é o total da lista.
    public QualidadeResponse qualidade() {
        return new QualidadeResponse(
                pendencias.contar(TipoPendencia.SUB_REDES_SEM_VLAN),
                pendencias.contar(TipoPendencia.SUB_REDES_SEM_GATEWAY),
                pendencias.contar(TipoPendencia.IPS_SEM_HOSTNAME),
                pendencias.contar(TipoPendencia.IPS_SEM_RESPONSAVEL),
                pendencias.contar(TipoPendencia.IPS_PARA_REVISAR),
                pendencias.contar(TipoPendencia.SUB_REDES_SEM_IPS),
                pendencias.contar(TipoPendencia.IPS_NUNCA_VISTOS),
                pendencias.contar(TipoPendencia.IPS_SEM_ATIVIDADE),
                pendencias.contar(TipoPendencia.IPS_ATIVOS_NAO_CADASTRADOS));
    }

    // Mesmo formato do restante do sistema: percentual de 0 a 100.
    private static double percentual(BigInteger ocupados, BigInteger total) {
        if (total.signum() == 0) {
            return 0;
        }
        return new BigDecimal(ocupados)
                .multiply(BigDecimal.valueOf(100))
                .divide(new BigDecimal(total), 2, RoundingMode.HALF_UP)
                .doubleValue();
    }
}