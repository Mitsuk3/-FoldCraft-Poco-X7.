/*
 * Hello Minecraft! Launcher
 * Copyright (C) 2026 huangyuhui <huanghongxun2008@126.com> and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package com.tungsten.fcl.terracotta;

import static com.tungsten.fclcore.util.Logging.LOG;

import com.google.gson.JsonParseException;
import com.tungsten.fcl.util.RegionUtils;
import com.tungsten.fclcore.util.StringUtils;
import com.tungsten.fclcore.util.gson.JsonUtils;
import com.tungsten.fclcore.util.gson.TolerableValidationException;
import com.tungsten.fclcore.util.gson.Validation;
import com.tungsten.fclcore.util.io.HttpRequest;

import org.jetbrains.annotations.Nullable;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.logging.Level;
import java.util.stream.Collectors;

/// @author Glavo
public final class TerracottaNodeList {
    private static final String NODE_LIST_URL = "https://terracotta.glavo.site/nodes";

    private static final class TerracottaNode implements Validation {
        private final String url;
        @Nullable
        private final String region;

        TerracottaNode(String url, @Nullable String region) {
            this.url = url;
            this.region = region;
        }

        String url() {
            return url;
        }

        @Nullable
        String region() {
            return region;
        }

        @Override
        public void validate() throws JsonParseException, TolerableValidationException {
            Validation.requireNonNull(url, "TerracottaNode.url cannot be null");
            try {
                new URI(url);
            } catch (URISyntaxException e) {
                throw new JsonParseException("Invalid URL: " + url, e);
            }
        }
    }

    private static volatile List<URI> list = java.util.Collections.emptyList();
    private static long nextRefresh;
    private static volatile String status = "Lista ainda não consultada";

    public static String diagnostic() { return status; }

    public static List<URI> fetch() {
        synchronized (TerracottaNodeList.class) {
            long now = android.os.SystemClock.elapsedRealtime();
            if (now < nextRefresh) return list;
            try {
                List<TerracottaNode> nodes = HttpRequest.GET(NODE_LIST_URL)
                        .getJson(JsonUtils.listTypeOf(TerracottaNode.class));
                List<URI> valid = nodes == null ? java.util.Collections.emptyList() :
                        nodes.stream()
                            .filter(node -> {
                                if (node == null) return false;
                                try { node.validate(); }
                                catch (Exception e) { return false; }
                                return StringUtils.isBlank(node.region())
                                        || (RegionUtils.isChinaMainlandMachine()
                                        == "CN".equalsIgnoreCase(node.region()));
                            })
                            .map(node -> URI.create(node.url()))
                            .filter(uri -> uri.getScheme() != null && uri.getHost() != null
                                    && uri.getUserInfo() == null)
                            .distinct().collect(Collectors.toList());
                if (!valid.isEmpty()) {
                    list = java.util.Collections.unmodifiableList(new java.util.ArrayList<>(valid));
                    nextRefresh = now + 300000L;
                    status = "Lista oficial: " + list.size() + " nós";
                    return list;
                }
                status = "Lista oficial vazia; usando alternativas disponíveis";
            } catch (Exception e) {
                status = "Lista oficial indisponível (" + e.getClass().getSimpleName() + ")";
                LOG.log(Level.WARNING, "Failed to fetch terracotta node list", e);
            }
            // Never cache a failed/empty download for the entire process.
            nextRefresh = android.os.SystemClock.elapsedRealtime() + 5000L;
            status += list.isEmpty() ? "; nós padrão do EasyTier" : "; cache anterior: " + list.size();
            return list;
        }
    }

    private TerracottaNodeList() {
    }
}