package fr.pau.univ.series.services;

import fr.pau.univ.series.dao.DaoFactory;
import fr.pau.univ.series.dao.impl.bdd.DaoBddHelper;
import fr.pau.univ.series.exception.DaoException;
import fr.pau.univ.series.model.Episode;
import fr.pau.univ.series.model.Saison;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.GenericEntity;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.MultivaluedHashMap;
import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.Response;

/**
 * API REST épisodes — PDF Rest API p.20 (+ CRUD Phase B/C).
 * <ul>
 * <li>GET /api/episode/{id}</li>
 * <li>POST /api/episode/add (titre, numero, saisonId, token admin)</li>
 * <li>PUT /api/episode/update (id, titre?, numero?, vu?, token admin)</li>
 * <li>DELETE /api/episode/delete/{id}?token=… (token admin)</li>
 * </ul>
 */
@Path("/episode")
public class EpisodeService {

	@GET
	@Path("/{id}")
	@Produces(MediaType.APPLICATION_JSON)
	public Response getEpisodeById(@PathParam("id") final int idEpisode) {
		try {
			final Episode ep = DaoFactory.getInstance().getEpisodeDao().readEpisode(idEpisode);
			if (ep == null) {
				return Response.status(Response.Status.NOT_FOUND).entity("Episode not found").build();
			}
			final GenericEntity<Episode> json = new GenericEntity<>(ep) {
			};
			return Response.ok().entity(json).build();
		} catch (final DaoException e) {
			return Response.status(Response.Status.INTERNAL_SERVER_ERROR).entity(e.getMessage()).build();
		}
	}

	@POST
	@Path("/add")
	@Consumes(MediaType.APPLICATION_FORM_URLENCODED)
	@Produces(MediaType.APPLICATION_JSON)
	public Response addEpisode(final MultivaluedMap<String, String> formParams) {
		final Response forbidden = AuthenticationService.requireAdmin(formParams);
		if (forbidden != null) {
			return forbidden;
		}
		// PDF p.20 : titre, numero et saisonId sont obligatoires.
		if (formParams.get("titre") == null || formParams.get("numero") == null
				|| formParams.get("saisonId") == null) {
			return Response.status(Response.Status.BAD_REQUEST).entity("Invalid parameters").build();
		}
		final String titre = formParams.getFirst("titre");
		final String numeroRaw = formParams.getFirst("numero");
		final String saisonIdRaw = formParams.getFirst("saisonId");
		if (titre == null || titre.isBlank() || numeroRaw == null || numeroRaw.isBlank() || saisonIdRaw == null
				|| saisonIdRaw.isBlank()) {
			return Response.status(Response.Status.BAD_REQUEST).entity("Invalid parameters").build();
		}
		final int numero;
		final int saisonId;
		try {
			numero = Integer.parseInt(numeroRaw.trim());
			saisonId = Integer.parseInt(saisonIdRaw.trim());
		} catch (final NumberFormatException e) {
			return Response.status(Response.Status.BAD_REQUEST)
					.entity("saisonId and numero must be integers").build();
		}
		final Saison s;
		try {
			s = DaoFactory.getInstance().getSaisonDao().readSaison(saisonId);
		} catch (final DaoException e) {
			return Response.status(Response.Status.INTERNAL_SERVER_ERROR).entity(e.getMessage()).build();
		}
		if (s == null) {
			return Response.status(Response.Status.NOT_FOUND).entity("Parent season not found").build();
		}
		try {
			final Episode ep = new Episode(titre.trim(), numero);
			DaoBddHelper.getInstance().beginTransaction();
			DaoFactory.getInstance().getEpisodeDao().createEpisode(ep, false);
			s.addEpisode(ep);
			DaoFactory.getInstance().getSaisonDao().updateSaison(s, false);
			DaoBddHelper.getInstance().commitTransaction();
			final GenericEntity<Episode> json = new GenericEntity<>(ep) {
			};
			return Response.status(Response.Status.CREATED).entity(json).build();
		} catch (final Exception e) {
			try {
				DaoBddHelper.getInstance().rollbackTransaction();
			} catch (final DaoException ignored) {
				// ignore
			}
			return Response.status(Response.Status.INTERNAL_SERVER_ERROR).entity(e.getMessage()).build();
		}
	}

	@PUT
	@Path("/update")
	@Consumes(MediaType.APPLICATION_FORM_URLENCODED)
	@Produces(MediaType.APPLICATION_JSON)
	public Response updateEpisode(final MultivaluedMap<String, String> formParams) {
		final Response forbidden = AuthenticationService.requireAdmin(formParams);
		if (forbidden != null) {
			return forbidden;
		}
		if (formParams.get("id") == null || formParams.getFirst("id") == null
				|| formParams.getFirst("id").isBlank()) {
			return Response.status(Response.Status.BAD_REQUEST).entity("Invalid parameters").build();
		}
		final int id;
		try {
			id = Integer.parseInt(formParams.getFirst("id").trim());
		} catch (final NumberFormatException e) {
			return Response.status(Response.Status.BAD_REQUEST).entity("id must be an integer").build();
		}
		try {
			final Episode ep = DaoFactory.getInstance().getEpisodeDao().readEpisode(id);
			if (ep == null) {
				return Response.status(Response.Status.NOT_FOUND).entity("Episode not found").build();
			}
			if (formParams.get("titre") != null && formParams.getFirst("titre") != null
					&& !formParams.getFirst("titre").isBlank()) {
				ep.setTitre(formParams.getFirst("titre").trim());
			}
			if (formParams.get("numero") != null && formParams.getFirst("numero") != null
					&& !formParams.getFirst("numero").isBlank()) {
				ep.setNumero(Integer.parseInt(formParams.getFirst("numero").trim()));
			}
			if (formParams.get("vu") != null && formParams.getFirst("vu") != null
					&& !formParams.getFirst("vu").isBlank()) {
				ep.setVu(Boolean.parseBoolean(formParams.getFirst("vu").trim()));
			}
			DaoFactory.getInstance().getEpisodeDao().updateEpisode(ep, true);
			final GenericEntity<Episode> json = new GenericEntity<>(ep) {
			};
			return Response.ok().entity(json).build();
		} catch (final NumberFormatException e) {
			return Response.status(Response.Status.BAD_REQUEST).entity("numero must be an integer").build();
		} catch (final DaoException e) {
			return Response.status(Response.Status.INTERNAL_SERVER_ERROR).entity(e.getMessage()).build();
		}
	}

	@DELETE
	@Path("/delete/{id}")
	@Produces(MediaType.APPLICATION_JSON)
	public Response deleteEpisode(@PathParam("id") final int idEpisode,
			@QueryParam("token") final String token) {
		final MultivaluedMap<String, String> params = new MultivaluedHashMap<>();
		if (token != null) {
			params.add("token", token);
		}
		final Response forbidden = AuthenticationService.requireAdmin(params);
		if (forbidden != null) {
			return forbidden;
		}
		try {
			final Episode ep = DaoFactory.getInstance().getEpisodeDao().readEpisode(idEpisode);
			if (ep == null) {
				return Response.status(Response.Status.NOT_FOUND).entity("Episode not found").build();
			}
			DaoFactory.getInstance().getEpisodeDao().deleteEpisode(ep, true);
			return Response.ok().entity("Episode deleted").build();
		} catch (final DaoException e) {
			return Response.status(Response.Status.INTERNAL_SERVER_ERROR).entity(e.getMessage()).build();
		}
	}
}
