package com.projeto.ipam.vlan;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.projeto.ipam.comum.ConflitoException;
import com.projeto.ipam.comum.RecursoNaoEncontradoException;
import com.projeto.ipam.comum.Textos;
import com.projeto.ipam.dominio.Dominio;
import com.projeto.ipam.dominio.DominioService;
import com.projeto.ipam.subrede.SubRedeRepository;
import com.projeto.ipam.vlan.AplicadorVlanPadrao;

@Service
@Transactional(readOnly = true)
public class VlanService {

    private final VlanRepository repository;
    private final DominioService dominioService;
    private final SubRedeRepository subRedeRepository;
    private final AplicadorVlanPadrao aplicadorVlanPadrao;

    public VlanService(VlanRepository repository, DominioService dominioService,
            SubRedeRepository subRedeRepository, AplicadorVlanPadrao aplicadorVlanPadrao) {
        this.repository = repository;
        this.dominioService = dominioService;
        this.subRedeRepository = subRedeRepository;
        this.aplicadorVlanPadrao = aplicadorVlanPadrao;
    }

    public List<Vlan> listarPorDominio(Long dominioId) {
        dominioService.buscarPorId(dominioId);
        return repository.findByDominioIdOrderByNumeroAsc(dominioId);
    }

    public Vlan buscarPorId(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException("VLAN " + id + " não encontrada"));
    }

    @Transactional
    public Vlan criar(Long dominioId, Integer numero, String nome, String descricao) {
        Dominio dominio = dominioService.buscarPorId(dominioId);
        if (repository.existsByDominioIdAndNumero(dominioId, numero)) {
            throw new ConflitoException("A VLAN " + numero
                    + " já está cadastrado no domínio '" + dominio.getNome() + "'");
        }
        return repository.save(new Vlan(dominio, numero,
                Textos.normalizar(nome), Textos.normalizar(descricao)));
    }

    @Transactional
    public Vlan atualizar(Long id, Integer numero, String nome, String descricao) {
        Vlan vlan = buscarPorId(id);
        Long dominioId = vlan.getDominio().getId();
        if (repository.existsByDominioIdAndNumeroAndIdNot(dominioId, numero, id)) {
            throw new ConflitoException("Já existe outra VLAN " + numero + " neste domínio");
        }
        vlan.atualizar(numero, Textos.normalizar(nome), Textos.normalizar(descricao));
        return vlan;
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
}