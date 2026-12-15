package com.projeto.ipam.atividade;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/*
 * Uma linha do "Top Sources" da FortiView, só com os campos que o IPAM usa.
 * ignoreUnknown: campos como f_user e unauthuser (nomes de usuários, dado pessoal)
 * nem chegam a ser lidos. Minimização por construção.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record LinhaTopSources(
        @JsonProperty("srcip") String srcip,
        @JsonProperty("srcip_hostname") String srcipHostname,
        @JsonProperty("mac_devtype_agg") String macDevtypeAgg,
        @JsonProperty("fortigate") String fortigate,
        @JsonProperty("srcintf") String srcintf,
        @JsonProperty("sessions") Long sessions) {
}