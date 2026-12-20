package com.reservations.api.resource.api;

import com.reservations.api.resource.api.dto.CreateResourceRequest;
import com.reservations.api.resource.api.dto.ResourceResponse;
import com.reservations.api.resource.api.dto.ResourceSummaryResponse;
import com.reservations.api.resource.service.ResourceService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/resources")
public class ResourceController {

    private final ResourceService resourceService;

    public ResourceController(ResourceService resourceService) {
        this.resourceService = resourceService;
    }

    @PostMapping
    public ResponseEntity<ResourceResponse> create(@Valid @RequestBody CreateResourceRequest request) {
        ResourceResponse created = resourceService.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    @GetMapping
    public List<ResourceSummaryResponse> list(
            @RequestParam(name = "includeInactive", defaultValue = "false") boolean includeInactive) {
        return resourceService.list(includeInactive);
    }

    @GetMapping("/{id}")
    public ResourceResponse get(@PathVariable("id") UUID id) {
        return resourceService.get(id);
    }

    @PostMapping("/{id}/deactivate")
    public ResourceResponse deactivate(@PathVariable("id") UUID id) {
        return resourceService.deactivate(id);
    }

    @PostMapping("/{id}/activate")
    public ResourceResponse activate(@PathVariable("id") UUID id) {
        return resourceService.activate(id);
    }
}
