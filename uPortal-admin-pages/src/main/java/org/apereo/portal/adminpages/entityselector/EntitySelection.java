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

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apereo.portal.layout.dlm.remoting.JsonEntityBean;
import org.apereo.portal.portlets.groupselector.EntityEnum;

/**
 * What a user has chosen in the {@link EntitySelector}, and what they may choose. A page keeps it
 * in a draft. An entity's key is its type and id, such as {@code group:local.0}.
 */
public class EntitySelection implements Serializable {

    private static final long serialVersionUID = 1L;

    private final LinkedHashSet<EntityEnum> types;
    private final boolean multiple;
    private final String root;
    private final LinkedHashMap<String, String> namesByKey = new LinkedHashMap<>();

    /**
     * @param types the types of entity that can be chosen
     * @param multiple whether more than one can be chosen. If not, a choice replaces the last one
     * @param root the group or category where browsing starts
     */
    public EntitySelection(Collection<EntityEnum> types, boolean multiple, JsonEntityBean root) {
        this.types = new LinkedHashSet<>(types);
        this.multiple = multiple;
        this.root = keyOf(root);
    }

    public static String keyOf(JsonEntityBean entity) {
        return entity.getEntityType() + ":" + entity.getId();
    }

    public void add(JsonEntityBean entity) {
        if (!canSelect(entity)) {
            throw new IllegalArgumentException("Can't select a " + entity.getEntityType());
        }
        if (!multiple) {
            namesByKey.clear();
        }
        final String name = entity.getName();
        namesByKey.put(keyOf(entity), name != null ? name : entity.getId());
    }

    public void remove(String key) {
        namesByKey.remove(key);
    }

    public boolean canSelect(JsonEntityBean entity) {
        return types.contains(entity.getEntityType());
    }

    public boolean isSelected(JsonEntityBean entity) {
        return namesByKey.containsKey(keyOf(entity));
    }

    public boolean isEmpty() {
        return namesByKey.isEmpty();
    }

    public boolean isMultiple() {
        return multiple;
    }

    public Set<EntityEnum> getTypes() {
        return types;
    }

    public String getRoot() {
        return root;
    }

    /** The names of the chosen entities by key, in the order they were chosen. */
    public Map<String, String> getNamesByKey() {
        return namesByKey;
    }

    public List<String> getKeys() {
        return new ArrayList<>(namesByKey.keySet());
    }
}
