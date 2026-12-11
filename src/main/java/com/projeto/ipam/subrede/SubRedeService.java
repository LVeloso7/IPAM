package com.projeto.ipam.subrede;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.projeto.ipam.comum.ConflitoException;
import com.projeto.ipam.comum.EnderecoRede;
import com.projeto.ipam.comum.RecursoNaoEncontradoException;
import com.projeto.ipam.comum.Textos;
import com.projeto.ipam.ip.ContagemPorSubRede;
import com.projeto.ipam.ip.EnderecoIpRepository;
import com.projeto.ipam.dominio.Dominio;
import com.projeto.ipam.dominio.DominioService;
import com.projeto.ipam.vlan.Vlan;
import com.projeto.ipam.vlan.VlanService;
import com.projeto.ipam.vrf.Vrf;
import com.projeto.ipam.vrf.VrfService;
import com.projeto.ipam.exclusao.AuditoriaExclusaoService;
import com.projeto.ipam.exclusao.TipoExclusao;

@Service
@Transactional(readOnly = true)
public class SubRedeService {

    private final SubRedeRepository repository;
    private final EnderecoIpRepository ipRepository;
    private final VrfService vrfService;
    private final DominioService dominioService;
    private final VlanService vlanService;
    private final AuditoriaExclusaoService auditoriaExclusao;

    public SubRedeService(SubRedeRepository repository,
            EnderecoIpRepository ipRepository,
            VrfService vrfService,
            DominioService dominioService,
            VlanService vlanService,
            AuditoriaExclusaoService auditoriaExclusao) {
        this.repository = repository;
        this.ipRepository = ipRepository;
        this.vrfService = vrfService;
        this.dominioService = dominioService;
        this.vlanService = vlanService;
        this.auditoriaExclusao = auditoriaExclusao;
    }

    // ---------------------------------------------------------------
    // Consultas
    // ---------------------------------------------------------------

    public List<SubRedeResponse> listarPorVrf(Long vrfId) {
        vrfService.buscarPorId(vrfId);
        return paraRespostas(repository.listarPorVrf(vrfId));
    }

    public List<SubRedeResponse> listarPorDominio(Long dominioId) {
        dominioService.buscarPorId(dominioId);
        return paraRespostas(repository.listarPorDominio(dominioId));
    }

    public List<SubRedeResponse> listarPorVlan(Long vlanId) {
        vlanService.buscarPorId(vlanId);
        return paraRespostas(repository.listarPorVlan(vlanId));
    }

    public List<SubRedeResponse> listarFilhas(Long id) {
        carregar(id);
        return paraRespostas(repository.listarFilhas(id));
    }

    // Mantém a ordem dos ids recebidos (a ordem da consulta que os escolheu).
    @Transactional(readOnly = true)
    public List<SubRedeResponse> listarPorIds(List<Long> ids) {
        Map<Long, SubRede> porId = repository.findAllById(ids).stream()
                .collect(Collectors.toMap(SubRede::getId, s -> s));
        return paraRespostas(ids.stream().map(porId::get).filter(Objects::nonNull).toList());
    }

    public SubRedeResponse buscarPorId(Long id) {
        return paraResposta(carregar(id));
    }

    public SubRedeResponse buscarRedeDoIp(Long vrfId, String ip) {
        vrfService.buscarPorId(vrfId);
        String ipNormalizado = EnderecoRede.normalizarIp(ip);

        return repository.encontrarRedeDoIp(vrfId, ipNormalizado)
                .map(this::paraResposta)
                .orElseThrow(() -> new RecursoNaoEncontradoException(
                        "Nenhuma sub-rede cadastrada contém o IP " + ipNormalizado));
    }

    // As 20 sub-redes mais ocupadas acima do limite, da mais para a menos ocupada.
    public List<SubRedeResponse> listarCriticas(double limite) {
        return paraRespostas(repository.findAll()).stream()
                .filter(s -> s.ocupacao().percentual() >= limite)
                .sorted(Comparator.comparingDouble(
                        (SubRedeResponse s) -> s.ocupacao().percentual()).reversed())
                .limit(20)
                .toList();
    }

    public List<SubRedeResponse> buscarQueContem(String ip) {
        return paraRespostas(repository.buscarQueContem(ip));
    }

    public List<SubRedeResponse> buscarContidasEm(String cidr) {
        return paraRespostas(repository.buscarContidasEm(cidr));
    }

    public List<SubRedeResponse> buscarPorPrefixo(String prefixo) {
        return paraRespostas(repository.buscarPorPrefixo(prefixo));
    }

    public List<SubRedeResponse> buscarPorDescricao(String termo) {
        return paraRespostas(
                repository.findTop50ByDescricaoContainingIgnoreCaseOrderByDescricaoAsc(termo));
    }

    // ---------------------------------------------------------------
    // Alterações
    // ---------------------------------------------------------------

    @Transactional
    public SubRedeResponse criar(Long vrfId, Long dominioId, String cidr, Long vlanId,
            String unidade, String descricao, String usuario) {
        String cidrNormalizado = EnderecoRede.normalizarCidr(cidr);
        Dominio dominio = dominioService.buscarPorId(dominioId);
        Vlan vlan = resolverVlan(vlanId);
        Vrf vrf = vrfService.bloquearParaAlteracao(vrfId);

        if (repository.existeNaVrf(vrfId, cidrNormalizado)) {
            throw new ConflitoException("A sub-rede " + cidrNormalizado
                    + " já está cadastrada na VRF '" + vrf.getNome() + "'");
        }

        SubRede pai = repository.encontrarPai(vrfId, cidrNormalizado).orElse(null);

        // Um IP já cadastrado não pode virar rede ou broadcast da nova sub-rede.
        for (String reservado : EnderecoRede.enderecosReservados(cidrNormalizado)) {
            if (ipRepository.existeNaVrf(vrfId, reservado)) {
                throw new ConflitoException("O IP " + reservado + " já está cadastrado e seria"
                        + " o endereço de rede ou de broadcast de " + cidrNormalizado);
            }
        }

        SubRede nova = new SubRede(vrf, dominio, cidrNormalizado, vlan,
                Textos.normalizar(unidade), Textos.normalizar(descricao), usuario);
        nova.definirPai(pai);

        repository.save(nova);
        repository.adotarFilhas(vrfId, nova.getId(), cidrNormalizado);

        if (pai != null) {
            ipRepository.moverParaNovaSubRede(pai.getId(), nova.getId(), cidrNormalizado);
        }

        return buscarPorId(nova.getId());
    }

    @Transactional
    public SubRedeResponse atualizar(Long id, Long dominioId, Long vlanId,
            String unidade, String descricao) {
        SubRede subRede = carregar(id);
        Dominio dominio = dominioService.buscarPorId(dominioId);
        Vlan vlan = resolverVlan(vlanId);

        subRede.atualizarDados(dominio, vlan,
                Textos.normalizar(unidade), Textos.normalizar(descricao));
        return paraResposta(subRede);
    }

    @Transactional(readOnly = true)
    public PreviaExclusaoSubRede previaExclusao(Long id) {
        SubRede s = carregar(id);
        long ips = ipRepository.countBySubRedeId(id);
        return new PreviaExclusaoSubRede(
                s.getCidr(),
                ips,
                repository.countByPaiId(id),
                s.getPai() != null ? s.getPai().getCidr() : null,
                ips == 0,
                ips == 0 ? null : bloqueioPorIps(s, ips));
    }

    @Transactional
    public void excluir(Long id, String autor, String motivo) {
        SubRede subRede = carregar(id);
        vrfService.bloquearParaAlteracao(subRede.getVrf().getId());

        long ips = ipRepository.countBySubRedeId(id);
        if (ips > 0) {
            throw new ConflitoException(bloqueioPorIps(subRede, ips));
        }

        // A fotografia é montada ANTES: o promoverFilhas limpa o contexto do Hibernate.
        String cidr = subRede.getCidr();
        String detalhes = detalhesParaAuditoria(subRede);

        repository.promoverFilhas(id);
        repository.deleteById(id);
        auditoriaExclusao.registrar(autor, TipoExclusao.SUB_REDE, cidr, detalhes, motivo);
    }

    private static String bloqueioPorIps(SubRede s, long ips) {
        return "A sub-rede " + s.getCidr() + " possui " + ips
                + (ips == 1 ? " endereço IP cadastrado" : " endereços IP cadastrados")
                + ". Exclua ou mova os IPs antes de excluir a sub-rede.";
    }

    private String detalhesParaAuditoria(SubRede s) {
        List<String> partes = new ArrayList<>();
        partes.add("Domínio: " + s.getDominio().getNome());
        partes.add("VRF: " + s.getVrf().getNome());
        if (s.getVlan() != null) {
            partes.add("VLAN: " + s.getVlan().getNumero() + " (" + s.getVlan().getNome() + ")");
        }
        if (s.getUnidade() != null) {
            partes.add("Unidade: " + s.getUnidade());
        }
        if (s.getDescricao() != null) {
            partes.add("Descrição: " + s.getDescricao());
        }
        long filhas = repository.countByPaiId(s.getId());
        if (filhas > 0) {
            partes.add(filhas + " sub-rede(s) contida(s) passaram para "
                    + (s.getPai() != null ? s.getPai().getCidr() : "o topo da hierarquia"));
        }
        return String.join("\n", partes);
    }

    // ---------------------------------------------------------------
    // Auxiliares
    // ---------------------------------------------------------------

    private SubRede carregar(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException(
                        "Sub-rede " + id + " não encontrada"));
    }

    // A VLAN precisa pertencer ao mesmo dominio da sub-rede.
    private Vlan resolverVlan(Long vlanId) {
        if (vlanId == null) {
            return null;
        }
        // A VLAN pode pertencer a outro domínio (ex.: VLAN de trânsito compartilhada).
        // A existência continua garantida pelo buscarPorId (404) e pela FK no banco.
        return vlanService.buscarPorId(vlanId);
    }

    // Ocupação de cada sub-rede da lista, calculada em lote: duas consultas para a
    // lista inteira (IPs por sub-rede e filhas de cada uma), sem N+1.
    // Pública para o painel reaproveitar exatamente a mesma regra das telas.
    @Transactional(readOnly = true)
    public Map<Long, EnderecoRede.Ocupacao> calcularOcupacoes(List<SubRede> subRedes) {
        if (subRedes.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = subRedes.stream().map(SubRede::getId).toList();

        Map<Long, Long> ipsPorSubRede = ipRepository.contarPorSubRedes(ids).stream()
                .collect(Collectors.toMap(
                        ContagemPorSubRede::getSubRedeId,
                        ContagemPorSubRede::getQuantidade));

        Map<Long, List<String>> filhasPorPai = repository.listarFilhasDe(ids).stream()
                .collect(Collectors.groupingBy(
                        FilhaResumo::getPaiId,
                        Collectors.mapping(FilhaResumo::getCidr, Collectors.toList())));

        return subRedes.stream().collect(Collectors.toMap(
                SubRede::getId,
                s -> EnderecoRede.calcularOcupacao(
                        s.getCidr(),
                        filhasPorPai.getOrDefault(s.getId(), List.of()),
                        ipsPorSubRede.getOrDefault(s.getId(), 0L))));
    }

    private List<SubRedeResponse> paraRespostas(List<SubRede> subRedes) {
        Map<Long, EnderecoRede.Ocupacao> ocupacoes = calcularOcupacoes(subRedes);
        return subRedes.stream()
                .map(s -> SubRedeResponse.de(s, ocupacoes.get(s.getId())))
                .toList();
    }

    // Atalho para converter uma única sub-rede.
    private SubRedeResponse paraResposta(SubRede subRede) {
        return paraRespostas(List.of(subRede)).get(0);
    }
}