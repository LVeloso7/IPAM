package com.projeto.ipam.dominio;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.projeto.ipam.comum.ConflitoException;
import com.projeto.ipam.comum.RecursoNaoEncontradoException;
import com.projeto.ipam.comum.Textos;
import com.projeto.ipam.subrede.SubRedeRepository;
import com.projeto.ipam.vlan.VlanRepository;
import com.projeto.ipam.vlan.AplicadorVlanPadrao;
import com.projeto.ipam.vlan.Vlan;
import com.projeto.ipam.exclusao.AuditoriaExclusaoService;
import com.projeto.ipam.exclusao.TipoExclusao;
import com.projeto.ipam.historico.AuditoriaAlteracaoService;
import com.projeto.ipam.historico.TipoAlteracao;

@Service
@Transactional(readOnly = true)
public class DominioService {

    private final DominioRepository repository;
    private final SubRedeRepository subRedeRepository;
    private final VlanRepository vlanRepository;
    private final AplicadorVlanPadrao aplicadorVlanPadrao;
    private final AuditoriaExclusaoService auditoriaExclusao;
    private final AuditoriaAlteracaoService auditoriaAlteracao;

    public DominioService(DominioRepository repository, SubRedeRepository subRedeRepository,
            VlanRepository vlanRepository, AplicadorVlanPadrao aplicadorVlanPadrao,
            AuditoriaExclusaoService auditoriaExclusao, AuditoriaAlteracaoService auditoriaAlteracao) {
        this.repository = repository;
        this.subRedeRepository = subRedeRepository;
        this.vlanRepository = vlanRepository;
        this.aplicadorVlanPadrao = aplicadorVlanPadrao;
        this.auditoriaExclusao = auditoriaExclusao;
        this.auditoriaAlteracao = auditoriaAlteracao;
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
    public Dominio atualizar(Long id, String nome, String descricao, String autor) {
        Dominio dominio = buscarPorId(id);
        String nomeLimpo = Textos.normalizar(nome);
        String descricaoLimpa = Textos.normalizar(descricao);
        if (repository.existsByNomeIgnoreCaseAndIdNot(nomeLimpo, id)) {
            throw new ConflitoException("Já existe outro domínio com o nome '" + nomeLimpo + "'");
        }

        // Guarda os valores antes de alterar: é o "de" do histórico.
        String nomeAnterior = dominio.getNome();
        String descricaoAnterior = dominio.getDescricao();
        dominio.atualizar(nomeLimpo, descricaoLimpa);

        auditoriaAlteracao.registrar(autor, TipoAlteracao.DOMINIO, id, nomeLimpo,
                "nome", nomeAnterior, nomeLimpo);
        auditoriaAlteracao.registrar(autor, TipoAlteracao.DOMINIO, id, nomeLimpo,
                "descricao", descricaoAnterior, descricaoLimpa);
        return dominio;
    }

    public PreviaExclusaoDominio previaExclusao(Long id) {
        Dominio dominio = buscarPorId(id);
        long subRedes = subRedeRepository.countByDominioId(id);
        List<String> emUso = vlanRepository.listarUsadasPorOutrosDominios(id).stream()
                .map(v -> v.getNumero() + " (" + v.getNome() + "), usada por "
                        + v.getCidr() + " em " + v.getDominioUsuario())
                .toList();
        List<String> vlans = vlanRepository.findByDominioIdOrderByNumeroAsc(id).stream()
                .map(v -> v.getNumero() + " (" + v.getNome() + ")")
                .toList();
        String bloqueio = bloqueio(dominio, subRedes, emUso);
        return new PreviaExclusaoDominio(dominio.getNome(), subRedes, vlans, emUso, bloqueio == null, bloqueio);
    }

    @Transactional
    public void excluir(Long id, String autor, String motivo) {
        Dominio dominio = buscarPorId(id);
        long subRedes = subRedeRepository.countByDominioId(id);
        List<String> emUso = vlanRepository.listarUsadasPorOutrosDominios(id).stream()
                .map(v -> v.getNumero() + " (" + v.getNome() + ")")
                .distinct()
                .toList();
        String bloqueio = bloqueio(dominio, subRedes, emUso);
        if (bloqueio != null) {
            throw new ConflitoException(bloqueio);
        }

        List<Vlan> vlans = vlanRepository.findByDominioIdOrderByNumeroAsc(id);
        List<String> detalhes = new ArrayList<>();
        if (dominio.getDescricao() != null) {
            detalhes.add("Descrição: " + dominio.getDescricao());
        }
        detalhes.add(vlans.isEmpty()
                ? "Nenhuma VLAN"
                : vlans.size() + " VLAN(s) excluída(s) junto: " + vlans.stream()
                        .map(v -> v.getNumero() + " (" + v.getNome() + ")")
                        .collect(Collectors.joining(", ")));

        // As VLANs saem antes: a FK vlan.dominio_id impediria apagar o domínio.
        vlanRepository.deleteAll(vlans);
        vlanRepository.flush();
        repository.delete(dominio);
        auditoriaExclusao.registrar(autor, TipoExclusao.DOMINIO, dominio.getNome(),
                String.join("\n", detalhes), motivo);
    }

    private static String bloqueio(Dominio dominio, long subRedes, List<String> vlansEmUso) {
        if (subRedes > 0) {
            return "O domínio '" + dominio.getNome() + "' possui " + subRedes
                    + " sub-rede(s). Exclua ou mova as sub-redes antes de excluir o domínio.";
        }
        if (!vlansEmUso.isEmpty()) {
            return "VLANs deste domínio são usadas por sub-redes de outros domínios. "
                    + "Troque a VLAN dessas sub-redes antes de excluir o domínio.";
        }
        return null;
    }
}
