package com.kaze.django.domain

data class Snippet(val label: String, val code: String)

object Snippets {
    private fun snippet(label: String, code: String) = Snippet(label, code.trimIndent() + "\n")

    private val python = listOf(
        snippet(
            "Model",
            """
            class Item(models.Model):
                title = models.CharField(max_length=200)
                created_at = models.DateTimeField(auto_now_add=True)

                def __str__(self):
                    return self.title
            """,
        ),
        snippet(
            "Function view",
            """
            def item_list(request):
                items = Item.objects.all()
                return render(request, "core/item_list.html", {"items": items})
            """,
        ),
        snippet(
            "Class view",
            """
            class ItemListView(ListView):
                model = Item
                context_object_name = "items"
            """,
        ),
        snippet("URL path", """path("items/", views.item_list, name="item-list"),"""),
        snippet(
            "Admin register",
            """
            @admin.register(Item)
            class ItemAdmin(admin.ModelAdmin):
                list_display = ("title", "created_at")
                search_fields = ("title",)
            """,
        ),
        snippet(
            "ModelForm",
            """
            class ItemForm(forms.ModelForm):
                class Meta:
                    model = Item
                    fields = ["title"]
            """,
        ),
    )

    private val html = listOf(
        snippet("for loop", "{% for item in items %}\n  <li>{{ item }}</li>\n{% empty %}\n  <li>-</li>\n{% endfor %}"),
        snippet("if", "{% if condition %}\n{% endif %}"),
        snippet("block", "{% block content %}\n{% endblock %}"),
        snippet("form", "<form method=\"post\">\n  {% csrf_token %}\n  {{ form.as_p }}\n  <button type=\"submit\">Save</button>\n</form>"),
    )

    fun forFile(name: String): List<Snippet> = when (name.substringAfterLast('.', "").lowercase()) {
        "py" -> python
        "html", "htm" -> html
        else -> emptyList()
    }
}
