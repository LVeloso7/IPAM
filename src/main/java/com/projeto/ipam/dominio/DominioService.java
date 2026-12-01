package com.projeto.ipam.dominio;

import java.util.List;

import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.projeto.ipam.comum.ConflitoException;
import com.projeto.ipam.comum.RecursoNaoEncontradoException;
import com.projeto.ipam.comum.Textos;
import com.projeto.ipam.subrede.SubRedeRepository;
import com.projeto.ipam.vlan.VlanRepository;
import com.projeto.ipam.vlan.AplicadorVlanPadrao;

@Service
@Transactional(readOnly = true)
public class DominioService {

    private final DominioRepository repository;
    private final SubRedeRepository subRedeRepository;
    private final VlanRepository vlanRepository;
    private final AplicadorVlanPadrao aplicadorVlanPadrao;

    public DominioService(DominioRepository repository, SubRedeRepository subRedeRepository,
            VlanRepository vlanRepository, AplicadorVlanPadrao aplicadorVlanPadrao) {
        this.repository = repository;
        this.subRedeRepository = subRedeRepository;
        this.vlanRepository = vlanRepository;
        this.aplicadorVlanPadrao = aplicadorVlanPadrao;
    }

    public List<Dominio> listar() {
        return repository.findAll(Sort.by(Dominio::getNome));
    }

    public Dominio buscarPorId(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Domínio " + id + " não encontrado"));
    }

    @Transactional
    public Dominio criar(String nome, String descricao) {
        String nomeLimpo = Textos.normalizar(nome);
        if (repository.existsByNomeIgnoreCase(nomeLimpo)) {
            throw new ConflitoException("Já existe um domínio com o nome '" + nomeLimpo + "'");
        }
        Dominio dominio = repository.save(new Dominio(nomeLimpo, Textos.normalizar(descricao)));
        aplicadorVlanPadrao.aplicar(dominio);
        return dominio;
    }

    @Transactional
    public Dominio atualizar(Long id, String nome, String descricao) {
        Dominio dominio = buscarPorId(id);
        String nomeLimpo = Textos.normalizar(nome);
        if (repository.existsByNomeIgnoreCaseAndIdNot(nomeLimpo, id)) {
            throw new ConflitoException("Já existe outro domínio com o nome '" + nomeLimpo + "'");
        }
        dominio.atualizar(nomeLimpo, Textos.normalizar(descricao));
        return dominio;
    }

    @Transactional
    public void excluir(Long id) {
        Dominio dominio = buscarPorId(id);
        if (subRedeRepository.existsByDominioId(id)) {
            throw new ConflitoException("O domínio '" + dominio.getNome()
                    + "' possui sub-redes e não pode ser excluído");
        }
        if (vlanRepository.existsByDominioId(id)) {
            throw new ConflitoException("O domínio '" + dominio.getNome()
                    + "' possui VLANs e não pode ser excluído");
        }
        repository.delete(dominio);
    }
}
