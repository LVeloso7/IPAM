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

    public PainelService(VrfRepository vrfRepository, DominioRepository dominioRepository,
                         SubRedeRepository subRedeRepository, VlanRepository vlanRepository,
                         EnderecoIpRepository enderecoIpRepository, SubRedeService subRedeService,
                         JdbcTemplate jdbc) {
        this.vrfRepository = vrfRepository;
        this.dominioRepository = dominioRepository;
        this.subRedeRepository = subRedeRepository;
        this.vlanRepository = vlanRepository;
        this.enderecoIpRepository = enderecoIpRepository;
        this.subRedeService = subRedeService;
        this.jdbc = jdbc;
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

    public QualidadeResponse qualidade() {
        // Links ponto a ponto (/30, /31) e hosts (/32, /127, /128) não têm gateway:
        // ficam fora da contagem de "sem gateway".
        return jdbc.queryForObject("""
                SELECT
                  (SELECT COUNT(*) FROM sub_rede WHERE vlan_id IS NULL) AS sem_vlan,
                  (SELECT COUNT(*) FROM sub_rede s
                    WHERE ((family(s.cidr) = 4 AND masklen(s.cidr) < 30)
                        OR (family(s.cidr) = 6 AND masklen(s.cidr) < 127))
                      AND NOT EXISTS (SELECT 1 FROM endereco_ip i
                                      WHERE i.sub_rede_id = s.id AND i.gateway)) AS sem_gateway,
                  (SELECT COUNT(*) FROM endereco_ip WHERE hostname IS NULL) AS sem_hostname,
                  (SELECT COUNT(*) FROM endereco_ip WHERE responsavel IS NULL) AS sem_responsavel,
                  (SELECT COUNT(*) FROM endereco_ip
                    WHERE descricao LIKE '%Identificação no phpIPAM:%') AS para_revisar
                """,
                (rs, n) -> new QualidadeResponse(
                        rs.getLong("sem_vlan"),
                        rs.getLong("sem_gateway"),
                        rs.getLong("sem_hostname"),
                        rs.getLong("sem_responsavel"),
                        rs.getLong("para_revisar")));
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