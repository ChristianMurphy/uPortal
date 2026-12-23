/**
 * Licensed to Apereo under one or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information regarding copyright ownership. Apereo
 * licenses this file to you under the Apache License, Version 2.0 (the "License"); you may not use
 * this file except in compliance with the License. You may obtain a copy of the License at the
 * following location:
 *
 * <p>http://www.apache.org/licenses/LICENSE-2.0
 *
 * <p>Unless required by applicable law or agreed to in writing, software distributed under the
 * License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either
 * express or implied. See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apereo.portal.adminpages.entityselector;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.apereo.portal.layout.dlm.remoting.IGroupListHelper;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.portlets.groupselector.EntityEnum;
import org.apereo.portal.security.IAuthorizationPrincipal;
import org.apereo.portal.security.IAuthorizationService;
import org.apereo.portal.security.IPermission;
import org.apereo.portal.security.IPerson;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * The server's side of {@code entity-selector/selector.html}. A page's controller gives it the
 * {@link EntitySelection} of a draft, puts the {@link View} into the model as {@code selector}, and
 * passes on what the user adds and removes.
 *
 * <p>A user finds and chooses only what they have permission to view, as in the REST API that the
 * portlets' selector uses.
 */
@Component
public class EntitySelector {

    private static final Comparator<JsonEntityBean> BY_NAME =
            Comparator.comparing(EntitySelector::nameOf, String.CASE_INSENSITIVE_ORDER);

    private final IGroupListHelper groupListHelper;
    private final IAuthorizationService authorizationService;

    public EntitySelector(
            IGroupListHelper groupListHelper, IAuthorizationService authorizationService) {
        this.groupListHelper = groupListHelper;
        this.authorizationService = authorizationService;
    }

    /**
     * What the selector shows.
     *
     * @param entity the key of the group to browse, or {@code null} for the selection's root
     * @param query what the user searches for, or {@code null}
     */
    public View view(
            EntitySelection selection,
            @Nullable String entity,
            @Nullable String query,
            IPerson person) {
        final boolean atRoot = entity == null || entity.equals(selection.getRoot());
        final JsonEntityBean browsed = find(entity == null ? selection.getRoot() : entity, true);
        if ((browsed == null || !browsed.getEntityType().isGroup()) && !atRoot) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        if (browsed != null && !canView(person, browsed)) {
            if (!atRoot) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN);
            }
            // Someone who may view only some groups can still search for them
            return new View(selection, null, atRoot, search(selection, query, person), query);
        }
        return new View(selection, browsed, atRoot, search(selection, query, person), query);
    }

    /** Adds or removes what the user asked for, once it was checked that they may. */
    public void apply(Change change, EntitySelection selection, IPerson person) {
        final String remove = change.remove;
        if (remove != null) {
            selection.remove(remove);
        }
        final String add = change.add;
        if (add != null) {
            final JsonEntityBean entity = find(add, false);
            if (entity == null || !selection.canSelect(entity)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
            }
            if (!canView(person, entity)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN);
            }
            selection.add(entity);
        }
    }

    /** The current entities behind the selection. One that was deleted since is left out. */
    public List<JsonEntityBean> getSelected(EntitySelection selection) {
        final List<JsonEntityBean> result = new ArrayList<>();
        for (final String key : selection.getKeys()) {
            final JsonEntityBean entity = find(key, false);
            if (entity != null) {
                result.add(entity);
            }
        }
        return result;
    }

    private List<JsonEntityBean> search(
            EntitySelection selection, @Nullable String query, IPerson person) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        return selection.getTypes().stream()
                .map(type -> groupListHelper.search(type.toString(), query.trim()))
                .flatMap(Collection::stream)
                .filter(entity -> canView(person, entity))
                .sorted(BY_NAME)
                .collect(Collectors.toList());
    }

    private @Nullable JsonEntityBean find(String key, boolean withChildren) {
        final String[] parts = key.split(":", 2);
        final EntityEnum type = EntityEnum.getEntityEnum(parts[0]);
        return type == null || parts.length < 2
                ? null
                : groupListHelper.getEntity(type.toString(), parts[1], withChildren);
    }

    /** The same rules as PortalPermissionEvaluator has for the REST API. */
    public boolean canView(IPerson person, JsonEntityBean entity) {
        final IAuthorizationPrincipal principal =
                authorizationService.newPrincipal(
                        person.getEntityIdentifier().getKey(),
                        person.getEntityIdentifier().getType());
        final String target = entity.getTargetString();
        switch (entity.getEntityType()) {
            case PERSON:
                return principal.hasPermission(
                        IPermission.PORTAL_USERS, IPermission.VIEW_USER_ACTIVITY, target);
            case PORTLET:
                return principal.hasPermission(
                        IPermission.PORTAL_SUBSCRIBE,
                        IPermission.PORTLET_SUBSCRIBER_ACTIVITY,
                        target);
            default:
                return principal.hasPermission(
                        IPermission.PORTAL_GROUPS, IPermission.VIEW_GROUP_ACTIVITY, target);
        }
    }

    private static String nameOf(JsonEntityBean entity) {
        final String name = entity.getName();
        return name != null ? name : entity.getId();
    }

    /** What the template shows. */
    public static final class View {

        private final EntitySelection selection;
        private final @Nullable JsonEntityBean entity;
        private final boolean atRoot;
        private final List<JsonEntityBean> results;
        private final @Nullable String query;

        private View(
                EntitySelection selection,
                @Nullable JsonEntityBean entity,
                boolean atRoot,
                List<JsonEntityBean> results,
                @Nullable String query) {
            this.selection = selection;
            this.entity = entity;
            this.atRoot = atRoot;
            this.results = results;
            this.query = query;
        }

        public EntitySelection getSelection() {
            return selection;
        }

        /** The group that is browsed, or {@code null} when the user may not view the root. */
        public @Nullable JsonEntityBean getEntity() {
            return entity;
        }

        public boolean isAtRoot() {
            return atRoot;
        }

        /** What the browsed group contains, by type. A type without members has an empty list. */
        public Map<String, List<JsonEntityBean>> getMembers() {
            final Map<String, List<JsonEntityBean>> result = new LinkedHashMap<>();
            final JsonEntityBean group = entity;
            if (group != null) {
                for (final EntityEnum type : selection.getTypes()) {
                    result.put(
                            type.toString(),
                            group.getChildren().stream()
                                    .filter(child -> child.getEntityType() == type)
                                    .sorted(BY_NAME)
                                    .collect(Collectors.toList()));
                }
            }
            return result;
        }

        public List<JsonEntityBean> getResults() {
            return results;
        }

        public @Nullable String getQuery() {
            return query;
        }

        public String key(JsonEntityBean member) {
            return EntitySelection.keyOf(member);
        }

        public String name(JsonEntityBean member) {
            return nameOf(member);
        }
    }

    /** What a form of the selector sent: the button that was used, and what was on the page. */
    public static final class Change {

        private @Nullable String add;
        private @Nullable String remove;
        private boolean next;
        private boolean back;
        private boolean cancel;
        private @Nullable String entity;
        private @Nullable String q;

        public void setAdd(String add) {
            this.add = add;
        }

        public void setRemove(String remove) {
            this.remove = remove;
        }

        public void setNext(String next) {
            this.next = true;
        }

        public void setBack(String back) {
            this.back = true;
        }

        public void setCancel(String cancel) {
            this.cancel = true;
        }

        public void setEntity(String entity) {
            this.entity = entity;
        }

        public void setQ(String q) {
            this.q = q;
        }

        public boolean goesOn() {
            return next;
        }

        public boolean goesBack() {
            return back;
        }

        public boolean cancels() {
            return cancel;
        }

        /** Shows the same group and search again, with the keyboard focus where the user was. */
        public void addTo(RedirectAttributes redirectAttributes) {
            if (entity != null) {
                redirectAttributes.addAttribute("entity", entity);
            }
            if (q != null) {
                redirectAttributes.addAttribute("q", q);
            }
            if (next) {
                // Next with nothing chosen
                redirectAttributes.addFlashAttribute("selectionMissing", true);
            }
            redirectAttributes.addFlashAttribute("lastChoice", add != null ? add : remove);
        }
    }
}
