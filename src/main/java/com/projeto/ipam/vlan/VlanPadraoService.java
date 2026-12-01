package com.projeto.ipam.vlan;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.projeto.ipam.comum.ConflitoException;
import com.projeto.ipam.comum.RecursoNaoEncontradoException;
import com.projeto.ipam.comum.Textos;

@Service
@Transactional(readOnly = true)
public class VlanPadraoService {

    private final VlanPadraoRepository repository;

    public VlanPadraoService(VlanPadraoRepository repository) {
        this.repository = repository;
    }

    public List<VlanPadrao> listar() {
        return repository.findAllByOrderByNumeroAsc();
    }

    public VlanPadrao buscarPorId(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException(
                        "VLAN padrão " + id + " não encontrada"));
    }

    @Transactional
    public VlanPadrao criar(Integer numero, String nome, String descricao) {
        if (repository.existsByNumero(numero)) {
            throw new ConflitoException("A VLAN " + numero + " já está no catálogo padrão");
        }
        return repository.save(new VlanPadrao(numero,
                Textos.normalizar(nome), Textos.normalizar(descricao)));
    }

    @Transactional
    public VlanPadrao atualizar(Long id, Integer numero, String nome, String descricao) {
        VlanPadrao vlan = buscarPorId(id);
        if (repository.existsByNumeroAndIdNot(numero, id)) {
            throw new ConflitoException("A VLAN " + numero + " já está no catálogo padrão");
        }
        vlan.atualizar(numero, Textos.normalizar(nome), Textos.normalizar(descricao));
        return vlan;
    }

    @Transactional
    public void excluir(Long id) {
        repository.delete(buscarPorId(id));
    }
}