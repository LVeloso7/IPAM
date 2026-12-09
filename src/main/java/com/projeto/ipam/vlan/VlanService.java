package com.projeto.ipam.vlan;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.projeto.ipam.comum.ConflitoException;
import com.projeto.ipam.comum.RecursoNaoEncontradoException;
import com.projeto.ipam.comum.Textos;
import com.projeto.ipam.dominio.Dominio;
import com.projeto.ipam.dominio.DominioService;
import com.projeto.ipam.subrede.ContagemPorVlan;
import com.projeto.ipam.subrede.SubRedeRepository;

@Service
@Transactional(readOnly = true)
public class VlanService {

    private final VlanRepository repository;
    private final VlanPadraoRepository padraoRepository;
    private final DominioService dominioService;
    private final SubRedeRepository subRedeRepository;
    private final AplicadorVlanPadrao aplicadorVlanPadrao;

    public VlanService(VlanRepository repository,
            VlanPadraoRepository padraoRepository,
            DominioService dominioService,
            SubRedeRepository subRedeRepository,
            AplicadorVlanPadrao aplicadorVlanPadrao) {
        this.repository = repository;
        this.padraoRepository = padraoRepository;
        this.dominioService = dominioService;
        this.subRedeRepository = subRedeRepository;
        this.aplicadorVlanPadrao = aplicadorVlanPadrao;
    }

    // ---------------------------------------------------------------
    // Consultas
    // ---------------------------------------------------------------

    public List<VlanResponse> listarPorDominio(Long dominioId) {
        dominioService.buscarPorId(dominioId);
        return paraRespostas(repository.findByDominioIdOrderByNumeroAsc(dominioId));
    }

    // Devolve a entidade: usada por outros Services, como o de sub-redes.
    public Vlan buscarPorId(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException("VLAN " + id + " não encontrada"));
    }

    public VlanResponse buscarResposta(Long id) {
        return paraResposta(buscarPorId(id));
    }

    // ---------------------------------------------------------------
    // Alterações
    // ---------------------------------------------------------------

    @Transactional
    public VlanResponse criar(Long dominioId, Integer numero, String nome, String descricao) {
        Dominio dominio = dominioService.buscarPorId(dominioId);
        if (repository.existsByDominioIdAndNumero(dominioId, numero)) {
            throw new ConflitoException("A VLAN " + numero
                    + " já está cadastrada no domínio '" + dominio.getNome() + "'");
        }
        Vlan vlan = repository.save(new Vlan(dominio, numero,
                Textos.normalizar(nome), Textos.normalizar(descricao)));
        return paraResposta(vlan);
    }

    @Transactional
    public VlanResponse atualizar(Long id, Integer numero, String nome, String descricao) {
        Vlan vlan = buscarPorId(id);
        Long dominioId = vlan.getDominio().getId();
        if (repository.existsByDominioIdAndNumeroAndIdNot(dominioId, numero, id)) {
            throw new ConflitoException("Já existe outra VLAN " + numero + " neste domínio");
        }
        vlan.atualizar(numero, Textos.normalizar(nome), Textos.normalizar(descricao));
        return paraResposta(vlan);
    }

    @Transactional
    public void excluir(Long id) {
        Vlan vlan = buscarPorId(id);
        if (subRedeRepository.existsByVlanId(id)) {
            throw new ConflitoException("A VLAN " + vlan.getNumero()
                    + " está em uso por sub-redes e não pode ser excluída");
        }
        repository.delete(vlan);
    }

    @Transactional
    public int aplicarPadrao(Long dominioId) {
        Dominio dominio = dominioService.buscarPorId(dominioId);
        return aplicadorVlanPadrao.aplicar(dominio);
    }

    @Transactional(readOnly = true)
    public List<VlanResumoResponse> listarTodas() {
        return repository.listarTodasComDominio().stream().map(VlanResumoResponse::de).toList();
    }

    // ---------------------------------------------------------------
    // Auxiliares
    // ---------------------------------------------------------------

    // Calcula a situação de cada VLAN em relação ao catálogo e conta suas
    // sub-redes,
    // com duas consultas no total.
    private List<VlanResponse> paraRespostas(List<Vlan> vlans) {
        if (vlans.isEmpty()) {
            return List.of();
        }

        Map<Integer, String> catalogo = padraoRepository.findAllByOrderByNumeroAsc().stream()
                .collect(Collectors.toMap(VlanPadrao::getNumero, VlanPadrao::getNome));

        List<Long> ids = vlans.stream().map(Vlan::getId).toList();
        Map<Long, Long> subRedesPorVlan = subRedeRepository.contarPorVlans(ids).stream()
                .collect(Collectors.toMap(ContagemPorVlan::getVlanId, ContagemPorVlan::getQuantidade));

        return vlans.stream()
                .map(vlan -> {
                    String nomePadrao = catalogo.get(vlan.getNumero());
                    SituacaoVlan situacao = nomePadrao == null
                            ? SituacaoVlan.LOCAL
                            : nomePadrao.equalsIgnoreCase(vlan.getNome())
                                    ? SituacaoVlan.PADRAO
                                    : SituacaoVlan.DIVERGENTE;
                    return VlanResponse.de(vlan, situacao, nomePadrao,
                            subRedesPorVlan.getOrDefault(vlan.getId(), 0L));
                })
                .toList();
    }

    private VlanResponse paraResposta(Vlan vlan) {
        return paraRespostas(List.of(vlan)).get(0);
    }
}