package fr.pau.univ.series.services;

import fr.pau.univ.series.dao.DaoFactory;
import fr.pau.univ.series.dao.impl.bdd.DaoBddHelper;
import fr.pau.univ.series.exception.DaoException;
import fr.pau.univ.series.model.Saison;
import fr.pau.univ.series.model.Serie;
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
 * API REST saisons — CRUD aligné sur le modèle PDF (POST/GET/PUT/DELETE).
 * <ul>
 * <li>GET /api/saison/{id}</li>
 * <li>POST /api/saison/add (serieId, nom, token admin ; numero optionnel)</li>
 * <li>PUT /api/saison/update (id, nom?, numero?, token admin)</li>
 * <li>DELETE /api/saison/delete/{id}?token=… (token admin)</li>
 * </ul>
 */
@Path("/saison")
public class SaisonService {

	@GET
	@Path("/{id}")
	@Produces(MediaType.APPLICATION_JSON)
	public Response getSaisonById(@PathParam("id") final int idSaison) {
		try {
			final Saison s = DaoFactory.getInstance().getSaisonDao().readSaison(idSaison);
			if (s == null) {
				return Response.status(Response.Status.NOT_FOUND).entity("Saison not found").build();
			}
			final GenericEntity<Saison> json = new GenericEntity<>(s) {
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
	public Response addSaison(final MultivaluedMap<String, String> formParams) {
		final Response forbidden = AuthenticationService.requireAdmin(formParams);
		if (forbidden != null) {
			return forbidden;
		}
		if (formParams.get("serieId") == null || formParams.get("nom") == null) {
			return Response.status(Response.Status.BAD_REQUEST).entity("Invalid parameters").build();
		}
		final int serieId;
		try {
			serieId = Integer.parseInt(formParams.getFirst("serieId"));
		} catch (final NumberFormatException e) {
			return Response.status(Response.Status.BAD_REQUEST).entity("serieId must be an integer").build();
		}
		final String nom = formParams.getFirst("nom");
		if (nom == null || nom.isBlank()) {
			return Response.status(Response.Status.BAD_REQUEST).entity("Invalid parameters").build();
		}
		try {
			final Serie serie = DaoFactory.getInstance().getSerieDao().readSerie(serieId);
			if (serie == null) {
				return Response.status(Response.Status.NOT_FOUND).entity("Parent serie not found").build();
			}
			final int numero;
			if (formParams.get("numero") != null && formParams.getFirst("numero") != null
					&& !formParams.getFirst("numero").isBlank()) {
				numero = Integer.parseInt(formParams.getFirst("numero"));
			} else {
				numero = serie.getSaisons().size() + 1;
			}
			final Saison saison = new Saison(nom.trim(), numero);
			// Persist explicite (comme les épisodes) + flush → id renseigné dans le 201.
			DaoBddHelper.getInstance().beginTransaction();
			DaoFactory.getInstance().getSaisonDao().createSaison(saison, false);
			serie.addSaison(saison);
			DaoFactory.getInstance().getSerieDao().updateSerie(serie, false);
			DaoBddHelper.getInstance().commitTransaction();
			final GenericEntity<Saison> json = new GenericEntity<>(saison) {
			};
			return Response.status(Response.Status.CREATED).entity(json).build();
		} catch (final NumberFormatException e) {
			return Response.status(Response.Status.BAD_REQUEST).entity("numero must be an integer").build();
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
	public Response updateSaison(final MultivaluedMap<String, String> formParams) {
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
			final Saison saison = DaoFactory.getInstance().getSaisonDao().readSaison(id);
			if (saison == null) {
				return Response.status(Response.Status.NOT_FOUND).entity("Saison not found").build();
			}
			if (formParams.get("nom") != null && formParams.getFirst("nom") != null
					&& !formParams.getFirst("nom").isBlank()) {
				saison.setNom(formParams.getFirst("nom").trim());
			}
			if (formParams.get("numero") != null && formParams.getFirst("numero") != null
					&& !formParams.getFirst("numero").isBlank()) {
				saison.setNumero(Integer.parseInt(formParams.getFirst("numero").trim()));
			}
			DaoFactory.getInstance().getSaisonDao().updateSaison(saison, true);
			final GenericEntity<Saison> json = new GenericEntity<>(saison) {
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
	public Response deleteSaison(@PathParam("id") final int idSaison,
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
			final Saison saison = DaoFactory.getInstance().getSaisonDao().readSaison(idSaison);
			if (saison == null) {
				return Response.status(Response.Status.NOT_FOUND).entity("Saison not found").build();
			}
			DaoFactory.getInstance().getSaisonDao().deleteSaison(saison, true);
			return Response.ok().entity("Saison deleted").build();
		} catch (final DaoException e) {
			return Response.status(Response.Status.INTERNAL_SERVER_ERROR).entity(e.getMessage()).build();
		}
	}
}
